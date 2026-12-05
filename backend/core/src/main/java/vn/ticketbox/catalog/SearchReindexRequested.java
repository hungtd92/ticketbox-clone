package vn.ticketbox.catalog;

import java.time.Instant;
import java.util.UUID;

public record SearchReindexRequested(UUID sourceEventId, UUID actorUserId, Instant occurredAt) {}
