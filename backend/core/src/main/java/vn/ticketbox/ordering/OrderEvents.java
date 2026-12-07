package vn.ticketbox.ordering;

import java.util.UUID;

public final class OrderEvents {
    private OrderEvents() {}

    public record OrderPaid(UUID orderId, UUID paymentId) {}

    public record OrderConfirmed(UUID orderId, UUID holdId) {}

    public record OrderRefundRequired(UUID orderId, UUID paymentId) {}

    public record OrderCreated(UUID orderId, UUID userId, UUID showtimeId, long total) {}
}
