package vn.ticketbox.ticketing;

import java.util.List;
import java.util.UUID;

public record TicketsIssued(UUID orderId, UUID userId, List<UUID> ticketIds) {
    public TicketsIssued {
        ticketIds = List.copyOf(ticketIds);
    }
}
