package vn.ticketbox.organizer;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ticketbox.api.model.AdminOrganizer;
import vn.ticketbox.api.model.Organizer;
import vn.ticketbox.organizer.internal.OrgAccessGuard;
import vn.ticketbox.organizer.internal.OrgAccessGuard.Membership;
import vn.ticketbox.platform.id.UuidV7;

@Service
public class OrganizerService {
    private final JdbcTemplate jdbc;
    private final OrgAccessGuard access;

    private final ApplicationEventPublisher events;

    OrganizerService(JdbcTemplate jdbc, OrgAccessGuard access, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.access = access;
        this.events = events;
    }

    @Transactional
    public Organizer register(UUID user, String name) {
        if (name.isBlank()) {
            throw new OrganizerException(
                    HttpStatus.BAD_REQUEST, "http_400", "Organizer name is required.");
        }
        jdbc.queryForObject("SELECT id FROM app.users WHERE id = ? FOR UPDATE", UUID.class, user);
        var memberships = access.memberships(user);
        if (!memberships.isEmpty()) {
            return profile(memberships.getFirst());
        }
        UUID id = UuidV7.next();
        jdbc.update(
                "INSERT INTO app.organizers (id, name, status) VALUES (?, ?, 'pending')",
                id,
                name.strip());
        jdbc.update(
                "INSERT INTO app.organizer_members (organizer_id, user_id, role) VALUES (?, ?,"
                        + " 'owner')",
                id,
                user);
        return new Organizer(name.strip(), id, Organizer.StatusEnum.PENDING);
    }

    public List<AdminOrganizer> pending() {
        return jdbc.query(
                "SELECT id, name, submitted_at FROM app.organizers WHERE status = 'pending' ORDER"
                        + " BY submitted_at, id",
                (row, index) ->
                        new AdminOrganizer(
                                row.getObject("id", UUID.class),
                                row.getString("name"),
                                row.getObject("submitted_at", OffsetDateTime.class)));
    }

    public Map<UUID, String> names(List<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> result = new HashMap<>();
        new NamedParameterJdbcTemplate(jdbc)
                .query(
                        "SELECT id, name FROM app.organizers WHERE id IN (:ids)",
                        Map.of("ids", ids),
                        row -> {
                            result.put(row.getObject("id", UUID.class), row.getString("name"));
                        });
        return result;
    }

    public Organizer reviewProfile(UUID id) {
        return jdbc.queryForObject(
                "SELECT id, name, status FROM app.organizers WHERE id = ?",
                (row, index) ->
                        new Organizer(
                                row.getString("name"),
                                row.getObject("id", UUID.class),
                                Organizer.StatusEnum.fromValue(row.getString("status"))),
                id);
    }

    @Transactional
    public void review(UUID id, UUID actor, String rejectionNote) {
        boolean approve = rejectionNote == null;
        int changed =
                jdbc.update(
                        "UPDATE app.organizers SET status = ?, review_note = ? WHERE id = ? AND"
                                + " status = 'pending'",
                        approve ? "approved" : "rejected",
                        rejectionNote,
                        id);
        if (changed != 1) {
            throw new OrganizerException(
                    HttpStatus.CONFLICT,
                    "invalid_state_transition",
                    "The organizer must be pending review.");
        }
        events.publishEvent(
                new OrganizerReviewed(
                        UuidV7.next(),
                        id,
                        approve ? "approve" : "reject",
                        actor,
                        rejectionNote,
                        Instant.now()));
    }

    public String name(UUID organizerId) {
        return jdbc.queryForObject(
                "SELECT name FROM app.organizers WHERE id = ?", String.class, organizerId);
    }

    public Organizer profile(UUID user) {
        return access.memberships(user).stream()
                .findFirst()
                .map(OrganizerService::profile)
                .orElseThrow(
                        () ->
                                new OrganizerException(
                                        HttpStatus.NOT_FOUND, "http_404", "Organizer not found."));
    }

    private static Organizer profile(Membership membership) {
        return new Organizer(
                        membership.name(),
                        membership.id(),
                        Organizer.StatusEnum.fromValue(membership.status()))
                .reviewNote(membership.reviewNote());
    }
}
