package vn.ticketbox.ordering;

import java.util.UUID;

public final class OrderEvents {
    private OrderEvents() {}

    public record OrderCreated(UUID orderId, UUID userId, UUID showtimeId, long total) {}
}
