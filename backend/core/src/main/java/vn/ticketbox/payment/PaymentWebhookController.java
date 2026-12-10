package vn.ticketbox.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import vn.ticketbox.api.model.MockPaymentWebhook;
import vn.ticketbox.platform.crypto.MockPaymentSignature;
import vn.ticketbox.platform.error.BusinessException;
import vn.ticketbox.platform.observability.MetricNames;

@RestController
class PaymentWebhookController {
    private final MeterRegistry metrics;
    private final PaymentService payments;
    private final ObjectMapper json;
    private final MockPaymentSignature signature;

    PaymentWebhookController(
            PaymentService payments,
            ObjectMapper json,
            @Value("${MOCK_PAYMENT_SECRET:}") String secret,
            MeterRegistry metrics) {
        this.payments = payments;
        this.metrics = metrics;
        this.json = json;
        this.signature = new MockPaymentSignature(secret);
    }

    // Bind the exact bytes before deserializing the schema declared in OpenAPI.
    @PostMapping(
            path = "/api/v1/payments/mock/webhook",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> receiveMockPaymentWebhook(
            @RequestBody byte[] body,
            @RequestHeader(name = "X-Timestamp", required = false) String timestamp,
            @RequestHeader(name = "X-Signature", required = false) String signed) {
        long now = Instant.now().getEpochSecond();
        long seconds;
        try {
            seconds = Long.parseLong(timestamp);
        } catch (NumberFormatException failure) {
            throw signatureInvalid();
        }
        if (seconds < now - 300
                || seconds > now + 300
                || !signature.matches(signed, timestamp + ".", body)) {
            throw signatureInvalid();
        }
        MockPaymentWebhook webhook;
        try {
            webhook = json.readValue(body, MockPaymentWebhook.class);
        } catch (IOException failure) {
            throw invalidPayload();
        }
        if (webhook == null
                || webhook.getTxnId() == null
                || !webhook.getTxnId().matches("[a-zA-Z0-9_-]{1,128}")
                || webhook.getOrderId() == null
                || webhook.getAmount() == null
                || webhook.getAmount() < 0
                || webhook.getStatus() == null
                || webhook.getOccurredAt() == null) {
            throw invalidPayload();
        }
        var result = payments.record(webhook);
        return switch (result) {
            case UNKNOWN_ORDER ->
                    throw new PaymentException(
                            HttpStatus.BAD_REQUEST, "order_not_found", "Đơn hàng không tồn tại.");
            case MISMATCH ->
                    throw new PaymentException(
                            HttpStatus.BAD_REQUEST,
                            "payment_amount_mismatch",
                            "Số tiền thanh toán không khớp.");
            case ACCEPTED, DUPLICATE -> {
                metrics.counter(
                                MetricNames.WEBHOOKS,
                                "result",
                                result == PaymentService.Result.ACCEPTED
                                        ? "processed"
                                        : "duplicate")
                        .increment();
                yield ResponseEntity.ok().build();
            }
        };
    }

    private PaymentException signatureInvalid() {
        metrics.counter(MetricNames.WEBHOOKS, "result", "invalid_signature").increment();
        return new PaymentException(
                HttpStatus.UNAUTHORIZED, "signature_invalid", "Chữ ký webhook không hợp lệ.");
    }

    private static PaymentException invalidPayload() {
        return new PaymentException(
                HttpStatus.BAD_REQUEST, "invalid_request", "Nội dung webhook không hợp lệ.");
    }

    private static class PaymentException extends BusinessException {
        PaymentException(HttpStatus status, String code, String message) {
            super(status, code, message);
        }
    }
}
