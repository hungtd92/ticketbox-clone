package vn.ticketbox.platform.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;

public final class JwtIssuer {
    public static final int EXPIRES_IN = 900;
    static final String QUEUE_AUDIENCE = "inventory";

    private static final Base64.Encoder ENCODE = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODE = Base64.getUrlDecoder();
    private static final Set<String> ROLES = Set.of("buyer", "organizer", "staff", "admin");

    private final PrivateKey privateKey;
    private final PublicKey publicKey;
    private final ObjectMapper json;
    private final Clock clock;
    private final String issuer;
    private final String audience;
    private final long loadTokenSeconds;
    private final String publicCoordinate;
    private final String kid;

    JwtIssuer(
            PrivateKey privateKey,
            PublicKey publicKey,
            ObjectMapper json,
            Clock clock,
            String issuer,
            String audience)
            throws GeneralSecurityException {
        this(privateKey, publicKey, json, clock, issuer, audience, Duration.ZERO);
    }

    JwtIssuer(
            PrivateKey privateKey,
            PublicKey publicKey,
            ObjectMapper json,
            Clock clock,
            String issuer,
            String audience,
            Duration loadTokenLifetime)
            throws GeneralSecurityException {
        this.loadTokenSeconds = loadTokenLifetime.toSeconds();
        this.privateKey = privateKey;
        this.publicKey = publicKey;
        this.json = json;
        this.clock = clock;
        this.issuer = issuer;
        this.audience = audience;
        byte[] encoded = publicKey.getEncoded();
        publicCoordinate =
                ENCODE.encodeToString(
                        Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length));
        kid = ENCODE.encodeToString(MessageDigest.getInstance("SHA-256").digest(encoded));
        if (!verifySignature(kid, sign(kid))) {
            throw new GeneralSecurityException("JWT keys do not form a pair");
        }
    }

    public static JwtIssuer fromPem(
            Path privatePath,
            Path publicPath,
            ObjectMapper json,
            Clock clock,
            String issuer,
            String audience,
            Duration loadTokenLifetime)
            throws GeneralSecurityException, IOException {
        var factory = KeyFactory.getInstance("Ed25519");
        return new JwtIssuer(
                factory.generatePrivate(
                        new PKCS8EncodedKeySpec(readPem(privatePath, "PRIVATE KEY"))),
                factory.generatePublic(new X509EncodedKeySpec(readPem(publicPath, "PUBLIC KEY"))),
                json,
                clock,
                issuer,
                audience,
                loadTokenLifetime);
    }

    private static byte[] readPem(Path path, String label) throws IOException {
        String pem = Files.readString(path).strip();
        String start = "-----BEGIN " + label + "-----";
        String end = "-----END " + label + "-----";
        if (!pem.startsWith(start) || !pem.endsWith(end)) {
            throw new IOException("Invalid JWT key PEM");
        }
        return Base64.getDecoder()
                .decode(
                        pem.substring(start.length(), pem.length() - end.length())
                                .replaceAll("\\s", ""));
    }

    public String issue(UUID id, String role) {
        return issue(id, role, EXPIRES_IN);
    }

    public String issueLoadBuyer(UUID id) {
        if (loadTokenSeconds <= 0) {
            throw new IllegalStateException("Loadtest token signing is disabled");
        }
        return issue(id, "buyer", loadTokenSeconds);
    }

    private String issue(UUID id, String role, long lifetimeSeconds) {
        long now = clock.instant().getEpochSecond();
        try {
            String input =
                    encodeJson(Map.of("alg", "EdDSA", "kid", kid, "typ", "JWT"))
                            + "."
                            + encodeJson(
                                    Map.of(
                                            "sub",
                                            id.toString(),
                                            "role",
                                            role,
                                            "iss",
                                            issuer,
                                            "aud",
                                            List.of(audience),
                                            "iat",
                                            now,
                                            "exp",
                                            now + lifetimeSeconds));
            return input + "." + ENCODE.encodeToString(sign(input));
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Cannot sign access token", e);
        }
    }

    public String issueQueueToken(UUID userId, UUID showtimeId, UUID queueId, Instant admittedAt) {
        try {
            String header = encodeJson(Map.of("alg", "EdDSA", "kid", kid, "typ", "queue+jwt"));
            String payload =
                    encodeJson(
                            Map.of(
                                    "sub", userId.toString(),
                                    "sid", showtimeId.toString(),
                                    "qid", queueId.toString(),
                                    "jti", queueId.toString(),
                                    "aud", List.of(QUEUE_AUDIENCE),
                                    "iat", admittedAt.getEpochSecond(),
                                    "exp", admittedAt.plusSeconds(600).getEpochSecond()));
            String input = header + "." + payload;
            return input + "." + ENCODE.encodeToString(sign(input));
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Cannot sign queue token", e);
        }
    }

    Clock clock() {
        return clock;
    }

    Jwt decode(String token) {
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3
                    || !verifySignature(parts[0] + "." + parts[1], DECODE.decode(parts[2]))) {
                throw invalid();
            }
            Map<String, Object> header =
                    json.readValue(DECODE.decode(parts[0]), new TypeReference<>() {});
            Map<String, Object> claims =
                    json.readValue(DECODE.decode(parts[1]), new TypeReference<>() {});
            if (!"EdDSA".equals(header.get("alg"))
                    || !kid.equals(header.get("kid"))
                    || "queue+jwt".equals(header.get("typ"))
                    || !issuer.equals(claims.get("iss"))
                    || !List.of(audience).equals(claims.get("aud"))
                    || !(claims.get("role") instanceof String role)
                    || !ROLES.contains(role)
                    || !(claims.get("sub") instanceof String subject)
                    || !UUID.fromString(subject).toString().equals(subject)) {
                throw invalid();
            }
            Instant issued = timestamp(claims.get("iat"));
            Instant expires = timestamp(claims.get("exp"));
            Instant now = clock.instant();
            if (!now.isBefore(expires)
                    || issued.isAfter(now)
                    || !(expires.equals(issued.plusSeconds(EXPIRES_IN))
                            || (loadTokenSeconds > 0
                                    && "buyer".equals(role)
                                    && expires.equals(issued.plusSeconds(loadTokenSeconds))))) {
                throw invalid();
            }
            return Jwt.withTokenValue(token)
                    .headers(h -> h.putAll(header))
                    .claims(c -> c.putAll(claims))
                    .issuedAt(issued)
                    .expiresAt(expires)
                    .build();
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            throw invalid();
        }
    }

    Map<String, String> publicJwk() {
        return Map.of(
                "kty",
                "OKP",
                "crv",
                "Ed25519",
                "x",
                publicCoordinate,
                "kid",
                kid,
                "alg",
                "EdDSA",
                "use",
                "sig");
    }

    private static Instant timestamp(Object value) {
        if (!(value instanceof Integer || value instanceof Long)) {
            throw invalid();
        }
        return Instant.ofEpochSecond(((Number) value).longValue());
    }

    private static BadJwtException invalid() {
        return new BadJwtException("Invalid access token");
    }

    private String encodeJson(Map<String, ?> value) throws IOException {
        return ENCODE.encodeToString(json.writeValueAsBytes(value));
    }

    private byte[] sign(String input) throws GeneralSecurityException {
        Signature signature = Signature.getInstance("Ed25519");
        signature.initSign(privateKey);
        signature.update(input.getBytes(StandardCharsets.US_ASCII));
        return signature.sign();
    }

    private boolean verifySignature(String input, byte[] signed) throws GeneralSecurityException {
        Signature signature = Signature.getInstance("Ed25519");
        signature.initVerify(publicKey);
        signature.update(input.getBytes(StandardCharsets.US_ASCII));
        return signature.verify(signed);
    }
}
