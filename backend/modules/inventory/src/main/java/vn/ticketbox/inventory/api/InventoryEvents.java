package vn.ticketbox.inventory.api;

import java.util.UUID;

public final class InventoryEvents {
    private InventoryEvents() {}

    public enum ReleaseReason {
        expired,
        cancelled
    }

    public record HoldReleased(UUID holdId, ReleaseReason reason) {}

    public record TicketTypesChanged(UUID eventId, UUID showtimeId, Long minPrice) {}
}
