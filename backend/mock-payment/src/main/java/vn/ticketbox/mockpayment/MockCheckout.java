package vn.ticketbox.mockpayment;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;
import vn.ticketbox.platform.crypto.MockPaymentSignature;
import vn.ticketbox.platform.id.UuidV7;

@RestController
class MockCheckout {
    private static final byte[] EMPTY_BODY = new byte[0];
    private static final String DEV_CONTROLS =
            """
<details><summary>Thử webhook</summary>
  <p><button name="action" value="repeat">Gửi lại webhook 3 lần</button></p>
  <p><label>Số giây <input name="delay" type="number" min="1" max="900" value="15"></label></p>
  <p><button name="action" value="delay">Gửi webhook sau N giây</button></p>
</details>
""";

    record Webhook(String txnId, UUID orderId, long amount, String status, Instant occurredAt) {}

    private final MockPaymentSignature signature;
    private final boolean dev;
    private final URI webhookUrl;
    private final ObjectMapper json;
    private final HttpClient client =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    MockCheckout(
            ObjectMapper json,
            Environment environment,
            @Value("${MOCK_PAYMENT_SECRET:}") String secret,
            @Value("${MOCK_PAYMENT_WEBHOOK_URL:http://127.0.0.1:8080/api/v1/payments/mock/webhook}")
                    URI webhookUrl) {
        this.json = json;
        this.signature = new MockPaymentSignature(secret);
        this.webhookUrl = webhookUrl;
        this.dev = environment.acceptsProfiles(Profiles.of("dev"));
    }

    @GetMapping("/healthz")
    ResponseEntity<Void> version() {
        return ResponseEntity.ok()
                .header("X-App-Version", System.getenv().getOrDefault("APP_VERSION", "dev"))
                .build();
    }

    @GetMapping("/health")
    String health() {
        return "ok";
    }

    @GetMapping(value = "/pay/{orderId}", produces = MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> checkout(
            @PathVariable UUID orderId,
            @RequestParam long amount,
            @RequestParam String returnUrl,
            @RequestParam long exp,
            @RequestParam String sig) {
        if (!valid(orderId, amount, returnUrl, exp, sig)) {
            return invalidLink();
        }
        return page(
                HttpStatus.OK,
                "Cổng thanh toán thử nghiệm",
                """
                <dl><dt>Mã đơn</dt><dd>%s</dd><dt>Số tiền</dt><dd>%s đ</dd></dl>
                <form method="post">
                  <p><button name="action" value="success">Thanh toán thành công</button></p>
                  <p><button name="action" value="failure">Thanh toán thất bại</button></p>
                  %s
                </form>
                """
                        .formatted(
                                orderId,
                                NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))
                                        .format(amount),
                                dev ? DEV_CONTROLS : ""));
    }

    @PostMapping(value = "/pay/{orderId}", produces = MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> pay(
            @PathVariable UUID orderId,
            @RequestParam long amount,
            @RequestParam String returnUrl,
            @RequestParam long exp,
            @RequestParam String sig,
            @RequestParam String action,
            @RequestParam(defaultValue = "0") int delay)
            throws InterruptedException {
        if (!valid(orderId, amount, returnUrl, exp, sig)) {
            return invalidLink();
        }
        int deliveries =
                switch (action) {
                    case "success", "failure" -> 1;
                    case "repeat" -> dev ? 3 : 0;
                    case "delay" -> dev && delay >= 1 && delay <= 900 ? 1 : 0;
                    default -> 0;
                };
        if (deliveries == 0) {
            return page(HttpStatus.BAD_REQUEST, "Thao tác không hợp lệ", "");
        }
        var webhook =
                new Webhook(
                        UuidV7.next().toString(),
                        orderId,
                        amount,
                        action.equals("failure") ? "FAILED" : "SUCCEEDED",
                        Instant.now());
        if (action.equals("delay")) {
            Thread.sleep(Duration.ofSeconds(delay));
        }
        try {
            byte[] body = json.writeValueAsBytes(webhook);
            String timestamp = Long.toString(Instant.now().getEpochSecond());
            var request =
                    HttpRequest.newBuilder(webhookUrl)
                            .timeout(Duration.ofSeconds(10))
                            .header("Content-Type", "application/json")
                            .header("X-Timestamp", timestamp)
                            .header("X-Signature", signature.sign(timestamp + ".", body))
                            .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                            .build();
            for (int delivery = 0; delivery < deliveries; delivery++) {
                var response = client.send(request, HttpResponse.BodyHandlers.discarding());
                if (response.statusCode() != 200) {
                    return webhookFailure();
                }
            }
        } catch (IOException failure) {
            return webhookFailure();
        }
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .location(redirect(returnUrl, orderId, !action.equals("failure")))
                .cacheControl(CacheControl.noStore())
                .build();
    }

    private static URI redirect(String returnUrl, UUID orderId, boolean paid) {
        URI target = URI.create(returnUrl);
        if (!"/me/tickets".equals(target.getPath())) {
            return target;
        }
        var builder =
                UriComponentsBuilder.fromUri(target)
                        .replaceQueryParam("paid")
                        .replaceQueryParam("orderId");
        if (paid) {
            builder.queryParam("paid", 1).queryParam("orderId", orderId);
        }
        return builder.build(true).toUri();
    }

    private boolean valid(UUID orderId, long amount, String returnUrl, long exp, String sig) {
        return amount >= 0
                && Instant.now().getEpochSecond() < exp
                && signature.matches(
                        sig,
                        MockPaymentSignature.checkout(orderId, amount, returnUrl, exp),
                        EMPTY_BODY);
    }

    private static ResponseEntity<String> webhookFailure() {
        return page(HttpStatus.BAD_GATEWAY, "Không gửi được webhook", "<p>Vui lòng thử lại.</p>");
    }

    private static ResponseEntity<String> invalidLink() {
        return page(
                HttpStatus.BAD_REQUEST,
                "Liên kết thanh toán không hợp lệ",
                "<p>Liên kết đã bị thay đổi hoặc hết hạn.</p>");
    }

    private static ResponseEntity<String> page(HttpStatus status, String title, String content) {
        return ResponseEntity.status(status)
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .body(
                        """
                        <!doctype html>
                        <html lang="vi">
                          <meta charset="utf-8">
                          <meta name="viewport" content="width=device-width, initial-scale=1">
                          <title>%s</title>
                          <link rel="stylesheet" href="/checkout.css">
                          <main><h1>%s</h1>%s</main>
                        </html>
                        """
                                .formatted(title, title, content));
    }
}
