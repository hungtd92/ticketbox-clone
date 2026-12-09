package vn.ticketbox.organizer.internal;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class OrgAccessGuard {
    private final JdbcTemplate jdbc;

    public OrgAccessGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Membership> memberships(UUID user) {
        return jdbc.query(
                """
                SELECT o.id, o.name, o.status, m.role, o.review_note
                FROM app.organizer_members m JOIN app.organizers o ON o.id = m.organizer_id
                WHERE m.user_id = ?
                ORDER BY CASE m.role WHEN 'owner' THEN 0 WHEN 'manager' THEN 1 ELSE 2 END, o.id
                """,
                (row, index) ->
                        new Membership(
                                row.getObject("id", UUID.class),
                                row.getString("name"),
                                row.getString("status"),
                                row.getString("role"),
                                row.getString("review_note")),
                user);
    }

    public List<UUID> readable(UUID user) {
        return memberships(user).stream().map(Membership::id).toList();
    }

    public List<UUID> writable(UUID user) {
        return memberships(user).stream().filter(Membership::canEdit).map(Membership::id).toList();
    }

    public List<CheckinShowtime> checkinShowtimes(UUID user) {
        return jdbc.query(
                """
                SELECT s.id, e.title, s.starts_at, v.name AS venue_name
                FROM app.showtimes s
                JOIN app.events e ON e.id = s.event_id
                JOIN app.venues v ON v.id = s.venue_id
                JOIN app.organizer_members m ON m.organizer_id = e.organizer_id
                WHERE m.user_id = ? AND m.role IN ('owner', 'manager', 'staff')
                ORDER BY s.starts_at, s.id
                """,
                (row, index) ->
                        new CheckinShowtime(
                                row.getObject("id", UUID.class),
                                row.getString("title"),
                                row.getObject("starts_at", OffsetDateTime.class),
                                row.getString("venue_name")),
                user);
    }

    public record CheckinShowtime(
            UUID id, String title, OffsetDateTime startsAt, String venueName) {}

    public boolean canCheckIn(UUID user, Set<UUID> showtimes) {
        if (showtimes.isEmpty()) {
            return false;
        }
        return JdbcClient.create(jdbc)
                        .sql(
                                """
                                SELECT count(*) FROM app.showtimes s
                                JOIN app.events e ON e.id = s.event_id
                                JOIN app.organizer_members m ON m.organizer_id = e.organizer_id
                                WHERE m.user_id = :user AND m.role IN ('owner', 'manager', 'staff')
                                  AND s.id IN (:showtimes)
                                """)
                        .param("user", user)
                        .param("showtimes", showtimes)
                        .query(Integer.class)
                        .single()
                == showtimes.size();
    }

    public record Membership(UUID id, String name, String status, String role, String reviewNote) {
        boolean canEdit() {
            return status.equals("approved") && (role.equals("owner") || role.equals("manager"));
        }
    }
}
