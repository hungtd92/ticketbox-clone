package vn.ticketbox.auth.internal;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.ticketbox.api.model.AuthUser;
import vn.ticketbox.auth.AuthService.BuyerContact;
import vn.ticketbox.platform.id.UuidV7;

@Repository
public class AuthRepository {
    private static final RowMapper<AuthUser> USER =
            (row, index) ->
                    new AuthUser(
                                    row.getObject("id", UUID.class),
                                    row.getString("email"),
                                    AuthUser.RoleEnum.fromValue(row.getString("role")))
                            .name(row.getString("name"))
                            .phone(row.getString("phone"));

    private final JdbcTemplate jdbc;

    public AuthRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public AuthUser findOrCreateBuyer(String email) {
        jdbc.update(
                """
                INSERT INTO app.users (id, email, role) VALUES (?, ?, 'buyer')
                ON CONFLICT (lower(email)) DO NOTHING
                """,
                UuidV7.next(),
                email);
        return jdbc.queryForObject(
                """
                SELECT id, email, name, phone, role FROM app.users WHERE lower(email) = ?
                """,
                USER,
                email);
    }

    public Map<UUID, BuyerContact> buyerContacts(Set<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return new NamedParameterJdbcTemplate(jdbc)
                .query(
                        "SELECT id, name, email FROM app.users WHERE id IN (:ids)",
                        Map.of("ids", ids),
                        rows -> {
                            var contacts = new HashMap<UUID, BuyerContact>();
                            while (rows.next()) {
                                contacts.put(
                                        rows.getObject("id", UUID.class),
                                        new BuyerContact(
                                                rows.getString("name"), rows.getString("email")));
                            }
                            return contacts;
                        });
    }

    public Optional<AuthUser> user(UUID id) {
        return jdbc
                .query("SELECT id, email, name, phone, role FROM app.users WHERE id = ?", USER, id)
                .stream()
                .findFirst();
    }

    public void insertToken(UUID id, UUID userId, UUID family, byte[] hash, Instant expires) {
        jdbc.update(
                """
                INSERT INTO app.refresh_tokens (id, user_id, family_id, token_hash, expires_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                id,
                userId,
                family,
                hash,
                expires.atOffset(ZoneOffset.UTC));
    }

    public Optional<RefreshToken> lockTokenFamily(byte[] hash) {
        var family =
                jdbc
                        .query(
                                "SELECT family_id FROM app.refresh_tokens WHERE token_hash = ?",
                                (row, index) -> row.getObject(1, UUID.class),
                                hash)
                        .stream()
                        .findFirst();
        if (family.isEmpty()) {
            return Optional.empty();
        }
        // Every rotation and revocation takes the same root row lock before reading token state.
        jdbc.queryForObject(
                "SELECT id FROM app.refresh_tokens WHERE id = ? FOR UPDATE",
                UUID.class,
                family.get());
        return jdbc
                .query(
                        """
                        SELECT id, user_id, family_id, expires_at, revoked_at
                        FROM app.refresh_tokens WHERE token_hash = ?
                        """,
                        (row, index) ->
                                new RefreshToken(
                                        row.getObject("id", UUID.class),
                                        row.getObject("user_id", UUID.class),
                                        row.getObject("family_id", UUID.class),
                                        row.getObject("expires_at", OffsetDateTime.class)
                                                .toInstant(),
                                        row.getObject("revoked_at", OffsetDateTime.class) != null),
                        hash)
                .stream()
                .findFirst();
    }

    public void revokeToken(UUID id) {
        jdbc.update("UPDATE app.refresh_tokens SET revoked_at = now() WHERE id = ?", id);
    }

    public void revokeFamily(UUID family) {
        jdbc.update(
                """
                UPDATE app.refresh_tokens SET revoked_at = now()
                WHERE family_id = ? AND revoked_at IS NULL
                """,
                family);
    }

    public record RefreshToken(
            UUID id, UUID userId, UUID family, Instant expires, boolean revoked) {}
}
