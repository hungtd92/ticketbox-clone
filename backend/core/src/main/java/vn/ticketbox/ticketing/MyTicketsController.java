package vn.ticketbox.ticketing;

import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import vn.ticketbox.api.TicketingApi;
import vn.ticketbox.api.model.MyTicket;

@RestController
class MyTicketsController implements TicketingApi {
    private final TicketService tickets;

    MyTicketsController(TicketService tickets) {
        this.tickets = tickets;
    }

    @Override
    public ResponseEntity<MyTicket> getMyTicket(UUID id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(tickets.get(subject(), id));
    }

    @Override
    public ResponseEntity<List<MyTicket>> listMyTickets(String tab) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(tickets.list(subject(), tab));
    }

    private static UUID subject() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }
}
