package vn.ticketbox.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;

class JwtIssuerTest {
    private static final Instant NOW = Instant.parse("2026-12-04T00:00:00Z");

    @Test
    void signsAndDecodesEd25519Jwt() throws Exception {
        var issuer = issuer();
        var id = UUID.randomUUID();
        var jwt = issuer.decode(issuer.issue(id, "buyer"));
        assertThat(jwt.getSubject()).isEqualTo(id.toString());
        assertThat(jwt.getClaimAsString("role")).isEqualTo("buyer");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("vehub");
        assertThat(jwt.getAudience()).containsExactly("vehub-api");
        assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plusSeconds(900));
        assertThat(jwt.getHeaders())
                .containsEntry("alg", "EdDSA")
                .containsEntry("kid", issuer.publicJwk().get("kid"));
    }

    @Test
    void rejectsOtherKeysAndExpiredTokens() throws Exception {
        var pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        var json = new ObjectMapper();
        var first =
                new JwtIssuer(
                        pair.getPrivate(),
                        pair.getPublic(),
                        json,
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        "vehub",
                        "vehub-api");
        String token = first.issue(UUID.randomUUID(), "buyer");
        var expired =
                new JwtIssuer(
                        pair.getPrivate(),
                        pair.getPublic(),
                        json,
                        Clock.fixed(NOW.plusSeconds(900), ZoneOffset.UTC),
                        "vehub",
                        "vehub-api");
        assertThatThrownBy(() -> issuer().decode(token)).isInstanceOf(BadJwtException.class);
        assertThatThrownBy(() -> expired.decode(token)).isInstanceOf(BadJwtException.class);
    }

    private JwtIssuer issuer() throws Exception {
        var pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        return new JwtIssuer(
                pair.getPrivate(),
                pair.getPublic(),
                new ObjectMapper(),
                Clock.fixed(NOW, ZoneOffset.UTC),
                "vehub",
                "vehub-api");
    }
}
