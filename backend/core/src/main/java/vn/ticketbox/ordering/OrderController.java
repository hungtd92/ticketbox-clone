package vn.ticketbox.ordering;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;
import vn.ticketbox.api.OrderingApi;
import vn.ticketbox.api.model.CreateOrderRequest;
import vn.ticketbox.api.model.OrderLine;
import vn.ticketbox.api.model.OrderResult;
import vn.ticketbox.platform.crypto.MockPaymentSignature;

@RestController
class OrderController implements OrderingApi {
    private final OrderService orders;
    private final String paymentBaseUrl;
    private final String webBaseUrl;
    private final MockPaymentSignature signature;
    private static final byte[] EMPTY_BODY = new byte[0];

    OrderController(
            OrderService orders,
            @Value("${ticketbox.payment.mock-base-url:http://127.0.0.1:8081}")
                    String paymentBaseUrl,
            @Value("${WEB_BASE_URL:http://127.0.0.1:3000}") String webBaseUrl,
            @Value("${MOCK_PAYMENT_SECRET:}") String secret) {
        this.orders = orders;
        this.webBaseUrl = webBaseUrl.replaceAll("/+$", "");
        this.signature = new MockPaymentSignature(secret);
        this.paymentBaseUrl = paymentBaseUrl.replaceAll("/+$", "");
    }

    @Override
    public ResponseEntity<OrderResult> createOrder(String idempotencyKey, CreateOrderRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(response(orders.create(subject(), body.getHoldId(), idempotencyKey)));
    }

    @Override
    public ResponseEntity<OrderResult> getOrder(UUID id) {
        return ResponseEntity.ok(response(orders.get(subject(), id)));
    }

    private OrderResult response(OrderService.OrderView view) {
        var order = view.order();
        var lines =
                view.lines().stream()
                        .map(
                                line ->
                                        new OrderLine(
                                                line.ticketTypeId(),
                                                line.name(),
                                                line.qty(),
                                                line.unitPrice()))
                        .toList();
        return new OrderResult(
                        order.id(),
                        OrderResult.StatusEnum.fromValue(order.status().name()),
                        lines,
                        order.subtotal(),
                        order.discount(),
                        order.fee(),
                        order.total(),
                        order.expiresAt(),
                        paymentUrl(order))
                .showtimeId(order.showtimeId());
    }

    private String paymentUrl(vn.ticketbox.ordering.internal.OrderStore.Order order) {
        String returnUrl = webBaseUrl + "/orders/" + order.id() + "/result";
        long exp = order.expiresAt().toEpochSecond();
        String signed =
                signature.sign(
                        MockPaymentSignature.checkout(order.id(), order.total(), returnUrl, exp),
                        EMPTY_BODY);
        return UriComponentsBuilder.fromUriString(paymentBaseUrl)
                .path("/pay/{id}")
                .queryParam("amount", order.total())
                .queryParam("returnUrl", "{returnUrl}")
                .queryParam("exp", exp)
                .queryParam("sig", signed)
                .encode()
                .buildAndExpand(order.id(), returnUrl)
                .toUriString();
    }

    private static UUID subject() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }
}
