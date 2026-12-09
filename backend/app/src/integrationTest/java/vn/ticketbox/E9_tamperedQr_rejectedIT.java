package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static ticketbox.checkin.v1.ScanOutcome.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class E9_tamperedQr_rejectedIT extends CheckinIntegrationFixture {
    @Test
    void rejectsModifiedPayloadModifiedSignatureAndForeignKey() throws Exception {
        var parts = qr.split("\\.");
        var encoder = java.util.Base64.getUrlEncoder().withoutPadding();
        var decoder = java.util.Base64.getUrlDecoder();
        var charset = java.nio.charset.StandardCharsets.UTF_8;
        var claims = new String(decoder.decode(parts[1]), charset);
        var payload =
                encoder.encodeToString(
                        claims.replace(ticket.toString(), UUID.randomUUID().toString())
                                .getBytes(charset));
        var signature = decoder.decode(parts[2]);
        signature[0] ^= 1;
        var changed = encoder.encodeToString(signature);

        var otherKey = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        var otherSigner = java.security.Signature.getInstance("Ed25519");
        otherSigner.initSign(otherKey.getPrivate());
        var input = parts[0] + "." + parts[1];
        otherSigner.update(input.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        var forged = encoder.encodeToString(otherSigner.sign());
        for (var invalid :
                List.of(
                        parts[0] + "." + payload + "." + parts[2],
                        input + "." + changed,
                        input + "." + forged)) {
            assertThat(submit("East", scan(invalid, showtime, now)).getOutcome())
                    .isEqualTo(SCAN_OUTCOME_INVALID_SIGNATURE);
        }
        assertThat(winner()).isNull();
    }
}
