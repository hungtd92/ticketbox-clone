package vn.ticketbox.ordering;

import java.util.List;
import java.util.UUID;

public final class OrderEvents {
    private OrderEvents() {}

    public record OrderPaid(UUID orderId, UUID paymentId) {}

    public record ConfirmedItem(UUID orderItemId, UUID ticketTypeId, String name, int qty) {}

    public record OrderConfirmed(
            UUID orderId, UUID userId, UUID showtimeId, List<ConfirmedItem> items) {
        public OrderConfirmed {
            items = List.copyOf(items);
        }
    }

    public record OrderRefundRequired(UUID orderId, UUID paymentId) {}

    public record OrderCreated(UUID orderId, UUID userId, UUID showtimeId, long total) {}
}
