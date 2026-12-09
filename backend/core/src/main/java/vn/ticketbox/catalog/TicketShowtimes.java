package vn.ticketbox.catalog;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class TicketShowtimes {
    public record Details(
            UUID showtimeId, OffsetDateTime startsAt, String eventName, String venueName) {}

    private final JdbcClient db;

    TicketShowtimes(JdbcClient db) {
        this.db = db;
    }

    public Map<UUID, Details> find(Collection<UUID> showtimeIds) {
        if (showtimeIds.isEmpty()) {
            return Map.of();
        }
        return db
                .sql(
                        """
SELECT s.id AS showtime_id, s.starts_at, e.title AS event_name, v.name AS venue_name
FROM app.showtimes s JOIN app.events e ON e.id = s.event_id
JOIN app.venues v ON v.id = s.venue_id
WHERE s.id IN (:showtimes)
""")
                .param("showtimes", showtimeIds)
                .query(Details.class)
                .list()
                .stream()
                .collect(Collectors.toMap(Details::showtimeId, Function.identity()));
    }
}
