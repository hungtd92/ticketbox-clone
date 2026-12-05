package vn.ticketbox.organizer;

import java.time.Instant;
import java.util.UUID;

public record OrganizerReviewed(
        UUID sourceEventId,
        UUID targetId,
        String action,
        UUID actorUserId,
        String note,
        Instant occurredAt) {}
