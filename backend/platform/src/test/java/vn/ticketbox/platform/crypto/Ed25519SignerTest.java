package vn.ticketbox.platform.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class Ed25519SignerTest {
    @Test
    void E9_rejectsTamperingAndDifferentSigningKey() throws Exception {
        var keys = KeyPairGenerator.getInstance("Ed25519");
        var json = new ObjectMapper();
        var signer = new Ed25519Signer(keys.generateKeyPair(), json);
        String jws = signer.issue(UUID.randomUUID(), UUID.randomUUID(), 1, Instant.EPOCH);
        String[] parts = jws.split("\\.");
        char replacement = parts[1].charAt(0) == 'A' ? 'B' : 'A';
        String tampered = parts[0] + "." + replacement + parts[1].substring(1) + "." + parts[2];

        assertThat(signer.verify(jws)).isTrue();
        assertThat(signer.verify(tampered)).isFalse();
        assertThat(signer.verify("invalid")).isFalse();
        assertThat(new Ed25519Signer(keys.generateKeyPair(), json).verify(jws)).isFalse();
    }
}
