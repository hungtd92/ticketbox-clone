package vn.ticketbox.ticketing;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import vn.ticketbox.api.model.MyTicket;
import vn.ticketbox.catalog.TicketShowtimes;
import vn.ticketbox.platform.error.BusinessException;

@Service
public class TicketService {
    private static final String SELECT =
            """
            SELECT id, order_id, showtime_id, ticket_type_name, code, status, qr_payload
            FROM app.tickets WHERE owner_user_id = :owner
            """;

    private record Ticket(
            UUID id,
            UUID orderId,
            UUID showtimeId,
            String ticketTypeName,
            String code,
            String status,
            String qrPayload) {}

    private final JdbcClient db;
    private final TicketShowtimes showtimes;

    TicketService(JdbcClient db, TicketShowtimes showtimes) {
        this.db = db;
        this.showtimes = showtimes;
    }

    List<MyTicket> list(UUID owner, String tab) {
        boolean past =
                switch (tab) {
                    case "past" -> true;
                    case "upcoming" -> false;
                    default ->
                            throw new TicketException(
                                    HttpStatus.BAD_REQUEST, "http_400", "Invalid ticket tab.");
                };
        var now = OffsetDateTime.now();
        var timeOrder = Comparator.comparing(MyTicket::getStartsAt);
        return enrich(db.sql(SELECT).param("owner", owner).query(Ticket.class).list()).stream()
                .filter(ticket -> ticket.getStartsAt().isBefore(now) == past)
                .sorted((past ? timeOrder.reversed() : timeOrder).thenComparing(MyTicket::getCode))
                .toList();
    }

    MyTicket get(UUID owner, UUID id) {
        var tickets =
                enrich(
                        db.sql(SELECT + " AND id = :id")
                                .param("owner", owner)
                                .param("id", id)
                                .query(Ticket.class)
                                .list());
        if (tickets.isEmpty()) {
            throw new TicketException(
                    HttpStatus.NOT_FOUND, "ticket_not_found", "Ticket not found.");
        }
        return tickets.getFirst();
    }

    public List<MyTicket> issuedTickets(TicketsIssued event) {
        return enrich(
                db.sql(
                                SELECT
                                        + " AND order_id = :order AND id IN (:tickets) ORDER BY"
                                        + " order_item_id, seq")
                        .param("owner", event.userId())
                        .param("order", event.orderId())
                        .param("tickets", event.ticketIds())
                        .query(Ticket.class)
                        .list());
    }

    private List<MyTicket> enrich(List<Ticket> tickets) {
        var schedules =
                showtimes.find(tickets.stream().map(Ticket::showtimeId).distinct().toList());
        return tickets.stream()
                .map(
                        ticket -> {
                            var details = schedules.get(ticket.showtimeId());
                            if (details == null) {
                                throw new IllegalStateException("Ticket showtime missing");
                            }
                            return new MyTicket(
                                    ticket.id(),
                                    ticket.orderId(),
                                    details.eventName(),
                                    details.showtimeId(),
                                    details.startsAt(),
                                    details.venueName(),
                                    ticket.ticketTypeName(),
                                    ticket.code(),
                                    MyTicket.StatusEnum.fromValue(ticket.status()),
                                    ticket.qrPayload());
                        })
                .toList();
    }

    private static final class TicketException extends BusinessException {
        TicketException(HttpStatus status, String code, String detail) {
            super(status, code, detail);
        }
    }
}
