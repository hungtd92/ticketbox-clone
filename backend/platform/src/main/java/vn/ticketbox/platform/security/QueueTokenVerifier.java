package vn.ticketbox.platform.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.EdECPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public final class QueueTokenVerifier {
    private static final Base64.Decoder BASE64 = Base64.getUrlDecoder();

    private final JwtIssuer issuer;
    private final ObjectMapper json;
    private final EdECPublicKey key;
    private final String kid;

    QueueTokenVerifier(JwtIssuer issuer, ObjectMapper json) throws GeneralSecurityException {
        this.issuer = issuer;
        this.json = json;
        Map<String, String> jwk = issuer.publicJwk();
        kid = jwk.get("kid");
        byte[] encoded =
                HexFormat.of()
                        .parseHex(
                                "302a300506032b6570032100"
                                        + HexFormat.of().formatHex(BASE64.decode(jwk.get("x"))));
        key =
                (EdECPublicKey)
                        KeyFactory.getInstance("Ed25519")
                                .generatePublic(new X509EncodedKeySpec(encoded));
    }

    public boolean isValid(String token, String userId, String showtimeId) {
        if (token == null || token.length() > 4096) {
            return false;
        }
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3) {
                return false;
            }
            JsonNode header = json.readTree(BASE64.decode(parts[0]));
            if (header == null
                    || !"queue+jwt".equals(header.path("typ").asText())
                    || !"EdDSA".equals(header.path("alg").asText())
                    || !kid.equals(header.path("kid").asText())) {
                return false;
            }
            Signature signature = Signature.getInstance("Ed25519");
            signature.initVerify(key);
            signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!signature.verify(BASE64.decode(parts[2]))) {
                return false;
            }
            JsonNode claims = json.readTree(BASE64.decode(parts[1]));
            if (claims == null) {
                return false;
            }
            JsonNode audience = claims.path("aud");
            JsonNode expiration = claims.path("exp");
            return audience.isArray()
                    && audience.size() == 1
                    && JwtIssuer.QUEUE_AUDIENCE.equals(audience.path(0).asText())
                    && expiration.isIntegralNumber()
                    && expiration.canConvertToLong()
                    && expiration.longValue() > issuer.clock().instant().getEpochSecond()
                    && userId.equals(claims.path("sub").asText())
                    && showtimeId.equals(claims.path("sid").asText());
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }
}
