package vn.ticketbox.ordering;

import java.time.Instant;
import java.util.UUID;

/** Payment facts accepted by Ordering. */
public final class PaymentEvents {
    private PaymentEvents() {}

    public record PaymentSucceeded(UUID paymentId, UUID orderId, Instant occurredAt) {}

    public record PaymentFailed(UUID paymentId, UUID orderId) {}
}
