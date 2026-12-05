package vn.ticketbox.catalog;

import java.time.Instant;
import java.util.UUID;

public record EventReviewed(
        UUID sourceEventId,
        UUID targetId,
        String action,
        UUID actorUserId,
        String note,
        Instant occurredAt) {}
