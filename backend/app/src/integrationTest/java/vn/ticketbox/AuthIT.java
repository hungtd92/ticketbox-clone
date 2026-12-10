package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthIT {
    private static final String AUTH = "/api/v1/auth";
    private static final String ME = "/api/v1/me";
    private static final AtomicInteger CLIENTS = new AtomicInteger();

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7")).withExposedPorts(6379);

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        AuthTestKeys.configure(registry);
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add(
                "spring.data.redis.url",
                () -> "redis://%s:%d".formatted(REDIS.getHost(), REDIS.getMappedPort(6379)));
    }

    @Autowired private TestRestTemplate http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StringRedisTemplate redis;
    @MockitoBean private JavaMailSender sender;

    private final String clientIp = "192.0.2." + CLIENTS.incrementAndGet();
    private final Map<String, LinkedBlockingQueue<String>> mail = new ConcurrentHashMap<>();

    @BeforeEach
    void collectMail() {
        doAnswer(
                        invocation -> {
                            assertThat(TransactionSynchronizationManager.isSynchronizationActive())
                                    .isFalse();
                            SimpleMailMessage message = invocation.getArgument(0);
                            String email = message.getTo()[0];
                            String code = message.getText().replaceFirst(".*?([0-9]{6}).*", "$1");
                            mail.computeIfAbsent(email, ignored -> new LinkedBlockingQueue<>())
                                    .add(code);
                            return null;
                        })
                .when(sender)
                .send(any(SimpleMailMessage.class));
    }

    @Test
    void acceptanceAndCooldownHaveSameShapeForExistingAndNewUsers() {
        String existing = email();
        String unknown = email();
        jdbc.update(
                "INSERT INTO app.users (id, email, role) VALUES (?, upper(?), 'admin')",
                UUID.randomUUID(),
                existing);
        var response = request(existing);
        var other = request(unknown);
        assertThat(response.getStatusCode().value()).isEqualTo(202);
        assertThat(other.getStatusCode()).isEqualTo(response.getStatusCode());
        assertThat(other.getBody()).isEqualTo(response.getBody());

        var first = request("  " + existing.toUpperCase(java.util.Locale.ROOT) + "  ");
        var second = request(unknown);
        assertRetry(first, "otp_cooldown", 60);
        assertRetry(second, "otp_cooldown", 60);
        assertThat(fieldNames(first.getBody())).isEqualTo(fieldNames(second.getBody()));
    }

    @Test
    void fifthWrongCodeLocksAndBlocksNewRequests() throws Exception {
        String email = email();
        String correct = requestCode(email);
        String wrong = correct.equals("000000") ? "000001" : "000000";
        for (int count = 1; count < 5; count++) {
            assertProblem(verify(email, wrong), 401, "otp_invalid");
        }
        assertRetry(verify(email, wrong), "otp_locked", 900);
        assertRetry(request(email), "otp_locked", 900);
        assertRetry(verify(email, correct), "otp_locked", 900);
        assertThat(mail.get(email).poll(250, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void expiredOtpIsRejected() throws Exception {
        var before = redis.keys("auth:*:otp");
        String email = email();
        String code = requestCode(email);
        var newKeys = new HashSet<>(redis.keys("auth:*:otp"));
        newKeys.removeAll(before);
        assertThat(newKeys).hasSize(1);
        String key = newKeys.iterator().next();
        assertThat(redis.getExpire(key)).isBetween(295L, 300L);
        redis.expire(key, Duration.ofMillis(1));
        org.awaitility.Awaitility.await().until(() -> Boolean.FALSE.equals(redis.hasKey(key)));
        assertProblem(verify(email, code), 401, "otp_expired");
    }

    @Test
    void otpIsSingleUseAndCreatesBuyer() throws Exception {
        String email = email();
        String code = requestCode(email);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM app.event_publication WHERE event_type = ?",
                                Integer.class,
                                "vn.ticketbox.auth.OtpRequested"))
                .isZero();
        var session = verify(email, code);
        assertThat(session.getStatusCode().value()).isEqualTo(200);
        assertThat(session.getBody().at("/user/role").asText()).isEqualTo("buyer");
        assertThat(session.getBody().at("/user/email").asText()).isEqualTo(email);
        assertThat(UUID.fromString(session.getBody().at("/user/id").asText()).version())
                .isEqualTo(7);
        assertProblem(verify(email, code), 401, "otp_expired");
    }

    @Test
    void rotatesRefreshAndRevokesFamilyOnReuse() throws Exception {
        String old = cookie(signIn());
        var refreshed = post("/refresh", null, old);
        assertThat(refreshed.getStatusCode().value()).isEqualTo(200);
        String current = cookie(refreshed);
        assertThat(current).isNotEqualTo(old);
        assertProblem(post("/refresh", null, old), 401, "refresh_invalid");
        assertProblem(post("/refresh", null, current), 401, "refresh_invalid");
    }

    @Test
    void logoutClearsCookieAndRevokesFamily() throws Exception {
        String refresh = cookie(signIn());
        var logout = post("/logout", null, refresh);
        assertThat(logout.getStatusCode().value()).isEqualTo(204);
        assertThat(logout.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        assertProblem(post("/refresh", null, refresh), 401, "refresh_invalid");
    }

    @Test
    void meRequiresValidAccessTokenAndJwksMatches() throws Exception {
        assertProblem(http.getForEntity(ME, JsonNode.class), 401, "http_401");
        var session = signIn();
        String access = session.getBody().path("accessToken").asText();
        assertThat(me(access).getBody()).isEqualTo(session.getBody().path("user"));
        assertThat(me(access).getStatusCode().value()).isEqualTo(200);

        var jwks = http.getForEntity("/.well-known/jwks.json", JsonNode.class);
        assertThat(jwks.getStatusCode().value()).isEqualTo(200);
        var key = jwks.getBody().at("/keys/0");
        assertThat(key.path("alg").asText()).isEqualTo("EdDSA");
        assertThat(key.path("crv").asText()).isEqualTo("Ed25519");
        assertThat(key.has("d")).isFalse();

        var split = access.split("\\.");
        String signed = split[0] + "." + split[1];
        var decoder = Base64.getUrlDecoder();
        var jwtHeader =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(decoder.decode(split[0]));
        assertThat(key.path("kid")).isEqualTo(jwtHeader.path("kid"));
        // The raw JWKS coordinate is the last 32 bytes of the Ed25519 SubjectPublicKeyInfo.
        byte[] prefix = java.util.HexFormat.of().parseHex("302a300506032b6570032100");
        byte[] coordinate = decoder.decode(key.path("x").asText());
        byte[] encoded = java.util.Arrays.copyOf(prefix, prefix.length + coordinate.length);
        System.arraycopy(coordinate, 0, encoded, prefix.length, coordinate.length);
        var verifier = Signature.getInstance("Ed25519");
        verifier.initVerify(
                java.security.KeyFactory.getInstance("Ed25519")
                        .generatePublic(new java.security.spec.X509EncodedKeySpec(encoded)));
        verifier.update(signed.getBytes(StandardCharsets.US_ASCII));
        assertThat(verifier.verify(decoder.decode(split[2]))).isTrue();

        var foreign = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        var signer = Signature.getInstance("Ed25519");
        signer.initSign(foreign.getPrivate());
        signer.update(signed.getBytes(StandardCharsets.US_ASCII));
        String forged =
                signed
                        + "."
                        + Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
        assertProblem(me(forged), 401, "http_401");
    }

    private ResponseEntity<JsonNode> signIn() throws Exception {
        String email = email();
        return verify(email, requestCode(email));
    }

    private String requestCode(String email) throws Exception {
        assertThat(request(email).getStatusCode().value()).isEqualTo(202);
        String code =
                mail.computeIfAbsent(email, ignored -> new LinkedBlockingQueue<>())
                        .poll(10, TimeUnit.SECONDS);
        assertThat(code).matches("[0-9]{6}");
        return code;
    }

    private static String email() {
        return UUID.randomUUID() + "@vehub.local";
    }

    private static HashSet<String> fieldNames(JsonNode body) {
        var fields = new HashSet<String>();
        body.fieldNames().forEachRemaining(fields::add);
        return fields;
    }

    private static void assertProblem(ResponseEntity<JsonNode> response, int status, String code) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType())
                .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getBody().path("code").asText()).isEqualTo(code);
    }

    private static void assertRetry(ResponseEntity<JsonNode> response, String code, int maximum) {
        assertProblem(response, 429, code);
        int seconds = response.getBody().path("retryAfterSeconds").asInt();
        assertThat(seconds).isBetween(1, maximum);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER))
                .isEqualTo(Integer.toString(seconds));
    }

    private static String cookie(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        String header = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(header)
                .contains(
                        "HttpOnly",
                        "Secure",
                        "SameSite=Lax",
                        "Path=/api/v1/auth",
                        "Max-Age=604800");
        return header.split(";", 2)[0];
    }

    private ResponseEntity<JsonNode> request(String email) {
        return post("/otp/request", Map.of("email", email), null);
    }

    private ResponseEntity<JsonNode> verify(String email, String code) {
        return post("/otp/verify", Map.of("email", email, "code", code), null);
    }

    private ResponseEntity<JsonNode> me(String token) {
        var headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return http.exchange(ME, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    private ResponseEntity<JsonNode> post(String path, Object body, String cookie) {
        var headers = new HttpHeaders();
        headers.set("X-Forwarded-For", clientIp);
        if (path.equals("/otp/request")) headers.set("X-Turnstile-Token", "dev-pass");
        headers.set("Idempotency-Key", UUID.randomUUID().toString());
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        if (cookie != null) {
            headers.set(HttpHeaders.COOKIE, cookie);
        }
        return http.postForEntity(AUTH + path, new HttpEntity<>(body, headers), JsonNode.class);
    }
}
