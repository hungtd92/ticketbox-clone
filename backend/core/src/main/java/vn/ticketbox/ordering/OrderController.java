package vn.ticketbox.ordering;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import vn.ticketbox.api.OrderingApi;
import vn.ticketbox.api.model.CreateOrderRequest;
import vn.ticketbox.api.model.OrderLine;
import vn.ticketbox.api.model.OrderResult;

@RestController
class OrderController implements OrderingApi {
    private final OrderService orders;
    private final String paymentBaseUrl;

    OrderController(
            OrderService orders,
            @Value("${ticketbox.payment.mock-base-url:http://127.0.0.1:8081}")
                    String paymentBaseUrl) {
        this.orders = orders;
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
                paymentBaseUrl + "/pay/" + order.id());
    }

    private static UUID subject() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }
}
