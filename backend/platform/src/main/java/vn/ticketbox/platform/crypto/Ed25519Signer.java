package vn.ticketbox.platform.crypto;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class Ed25519Signer {
    private static final Base64.Encoder ENCODE = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODE = Base64.getUrlDecoder();

    private final KeyPair keys;
    private final ObjectMapper json;
    private final String kid;
    private final String header;

    @Autowired
    Ed25519Signer(KeyProvider provider, ObjectMapper json)
            throws GeneralSecurityException, IOException {
        this(provider.keys(), json);
    }

    Ed25519Signer(KeyPair keys, ObjectMapper json) throws GeneralSecurityException, IOException {
        this.keys = keys;
        this.json = json;
        kid =
                ENCODE.encodeToString(
                        MessageDigest.getInstance("SHA-256").digest(keys.getPublic().getEncoded()));
        header = ENCODE.encodeToString(json.writeValueAsBytes(Map.of("alg", "EdDSA", "kid", kid)));
        if (!verify(issue(new UUID(0, 0), new UUID(0, 0), 1, Instant.EPOCH))) {
            throw new GeneralSecurityException("QR keys do not form a pair");
        }
    }

    public String issue(UUID ticketId, UUID showtimeId, int version, Instant issuedAt) {
        try {
            String payload =
                    ENCODE.encodeToString(
                            json.writeValueAsBytes(
                                    Map.of(
                                            "tid",
                                            ticketId,
                                            "sid",
                                            showtimeId,
                                            "v",
                                            version,
                                            "iat",
                                            issuedAt.getEpochSecond())));
            String input = header + "." + payload;
            var signature = Signature.getInstance("Ed25519");
            signature.initSign(keys.getPrivate());
            signature.update(input.getBytes(StandardCharsets.US_ASCII));
            return input + "." + ENCODE.encodeToString(signature.sign());
        } catch (GeneralSecurityException | IOException exception) {
            throw new IllegalStateException("Cannot sign ticket QR", exception);
        }
    }

    public boolean verify(String jws) {
        try {
            String[] parts = jws.split("\\.", -1);
            if (parts.length != 3 || parts[1].isEmpty()) {
                return false;
            }
            var protectedHeader = json.readTree(DECODE.decode(parts[0]));
            if (!"EdDSA".equals(protectedHeader.path("alg").asText())
                    || !kid.equals(protectedHeader.path("kid").asText())) {
                return false;
            }
            var signature = Signature.getInstance("Ed25519");
            signature.initVerify(keys.getPublic());
            signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            return signature.verify(DECODE.decode(parts[2]));
        } catch (GeneralSecurityException | IOException | IllegalArgumentException exception) {
            return false;
        }
    }
}
