package vn.ticketbox.organizer;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ticketbox.api.model.Organizer;
import vn.ticketbox.organizer.internal.OrgAccessGuard;
import vn.ticketbox.organizer.internal.OrgAccessGuard.Membership;
import vn.ticketbox.platform.id.UuidV7;

@Service
public class OrganizerService {
    private final JdbcTemplate jdbc;
    private final OrgAccessGuard access;

    OrganizerService(JdbcTemplate jdbc, OrgAccessGuard access) {
        this.jdbc = jdbc;
        this.access = access;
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
                Organizer.StatusEnum.fromValue(membership.status()));
    }
}
