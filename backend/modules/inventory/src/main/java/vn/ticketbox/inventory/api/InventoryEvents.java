package vn.ticketbox.inventory.api;

import java.util.UUID;

public final class InventoryEvents {
    private InventoryEvents() {}

    public record TicketTypesChanged(UUID eventId, UUID showtimeId, Long minPrice) {}
}
