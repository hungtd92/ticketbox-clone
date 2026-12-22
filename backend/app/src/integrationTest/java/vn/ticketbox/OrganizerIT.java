package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.startupcheck.OneShotStartupCheckStrategy;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.containers.wait.strategy.WaitAllStrategy;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import org.yaml.snakeyaml.Yaml;
import vn.ticketbox.catalog.internal.CoverStorage;
import vn.ticketbox.platform.security.JwtIssuer;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrganizerIT {
    private static final String EVENTS = "/events";
    private static final String ORGANIZERS = "/organizers";
    private static final String BUCKET = "event-covers";
    private static final byte[] PNG =
            Base64.getDecoder()
                    .decode(
                            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jWqkAAAAASUVORK5CYII=");
    private static final Map<String, String> EVENT =
            Map.of("title", "Đêm nhạc sống", "category", "Nhạc sống", "description", "Acoustic");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7")).withExposedPorts(6379);

    private static final Network STORAGE_NETWORK = Network.newNetwork();
    private static final Map<?, ?> MINIO_IMAGES = minioImages();

    @Container
    private static final GenericContainer<?> MINIO =
            new GenericContainer<>(minioImage("minio-server"))
                    .withNetwork(STORAGE_NETWORK)
                    .withNetworkAliases("minio")
                    .withEnv("MINIO_ROOT_USER", "ticketbox")
                    .withEnv("MINIO_ROOT_PASSWORD", "ticketbox-local-storage")
                    .withCommand("server", "/data")
                    .withExposedPorts(9000)
                    .waitingFor(Wait.forHttp("/minio/health/ready"));

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        AuthTestKeys.configure(registry);
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add(
                "spring.data.redis.url",
                () -> "redis://%s:%d".formatted(REDIS.getHost(), REDIS.getMappedPort(6379)));
        registry.add(
                "S3_ENDPOINT",
                () -> "http://%s:%d".formatted(MINIO.getHost(), MINIO.getMappedPort(9000)));
        registry.add("S3_ACCESS_KEY", () -> "ticketbox");
        registry.add("S3_SECRET_KEY", () -> "ticketbox-local-storage");
        registry.add("S3_BUCKET", () -> BUCKET);
    }

    @BeforeAll
    static void createBucket() {
        runMinioClient("mb", "--ignore-existing", "storage/" + BUCKET);
        runMinioClient("anonymous", "set", "download", "storage/" + BUCKET);
    }

    private static void runMinioClient(String... command) {
        try (var client =
                new GenericContainer<>(minioImage("minio-client"))
                        .withNetwork(STORAGE_NETWORK)
                        .withEnv(
                                "MC_HOST_storage",
                                "http://ticketbox:ticketbox-local-storage@minio:9000")
                        .withCopyFileToContainer(
                                MountableFile.forHostPath(
                                        System.getProperty("ticketbox.covers.policy"), 0644),
                                "/tmp/policy.json")
                        .withEnv("MC_CONFIG_DIR", "/tmp/mc")
                        .withCommand(command)
                        .withStartupCheckStrategy(new OneShotStartupCheckStrategy())
                        .waitingFor(new WaitAllStrategy())) {
            client.start();
        }
    }

    private static Map<?, ?> minioImages() {
        Path compose = Path.of(System.getProperty("ticketbox.compose.file"));
        try (var source = Files.newBufferedReader(compose)) {
            Map<?, ?> config = new Yaml().load(source);
            return (Map<?, ?>) config.get("x-minio-images");
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read pinned MinIO images from Compose", e);
        }
    }

    private static DockerImageName minioImage(String name) {
        String context = (String) MINIO_IMAGES.get(name);
        return DockerImageName.parse(context.substring("docker-image://".length()));
    }

    @LocalServerPort private int port;
    @Autowired private JwtIssuer jwt;
    @Autowired private JdbcTemplate jdbc;
    @MockitoSpyBean private CoverStorage covers;
    @Autowired private ObjectMapper json;
    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void stagingPolicyAllowsOnlyAnonymousCoverReads() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            runMinioClient("mb", "--ignore-existing", "storage/covers");
            runMinioClient("anonymous", "set-json", "/tmp/policy.json", "storage/covers");
        }
        runMinioClient("cp", "/tmp/policy.json", "storage/covers/event-covers/test.json");
        runMinioClient("cp", "/tmp/policy.json", "storage/covers/private.json");
        URI bucket =
                URI.create(
                        "http://" + MINIO.getHost() + ":" + MINIO.getMappedPort(9000) + "/covers/");
        URI cover = bucket.resolve("event-covers/test.json");
        assertThat(anonymousStatus(cover, "GET")).isEqualTo(200);
        assertThat(anonymousStatus(cover, "HEAD")).isEqualTo(200);
        assertThat(anonymousStatus(bucket.resolve("private.json"), "GET")).isEqualTo(403);
        assertThat(anonymousStatus(bucket, "GET")).isEqualTo(403);
        assertThat(anonymousStatus(cover, "PUT")).isEqualTo(403);
        assertThat(anonymousStatus(cover, "DELETE")).isEqualTo(403);
    }

    private int anonymousStatus(URI uri, String method) throws IOException, InterruptedException {
        return client.send(
                        HttpRequest.newBuilder(uri)
                                .method(method, HttpRequest.BodyPublishers.noBody())
                                .build(),
                        HttpResponse.BodyHandlers.discarding())
                .statusCode();
    }

    @Test
    void pendingOrganizerCannotCreateEventEvenWithOrganizerJwtRole() throws Exception {
        UUID user = user();
        String token = jwt.issue(user, "organizer");
        var registered = call(token, "POST", ORGANIZERS, Map.of("name", "BTC mới"));
        assertThat(body(registered, 201).path("status").asText()).isEqualTo("pending");
        assertThat(body(call(token, "GET", ORGANIZERS + "/me", null), 200))
                .isEqualTo(json.readTree(registered.body()));
        problem(call(token, "POST", EVENTS, EVENT), 403, "organizer_not_approved");
    }

    @Test
    void organizerCannotReadUpdateOrDeleteAnotherOrganizersEvent() throws Exception {
        String owner = approved();
        String other = approved();
        String event = createEvent(owner, EVENT);
        String showtime =
                body(call(owner, "POST", event + "/showtimes", schedule()), 201)
                        .path("id")
                        .asText();

        assertThat(body(call(other, "GET", EVENTS, null), 200).isEmpty()).isTrue();
        problem(call(other, "GET", event, null), 404, "http_404");
        problem(call(other, "PATCH", event, EVENT), 404, "http_404");
        problem(call(other, "DELETE", event, null), 404, "http_404");
        problem(call(other, "POST", event + "/submit", null), 404, "http_404");
        problem(call(other, "GET", event + "/showtimes", null), 404, "http_404");
        problem(call(other, "PATCH", "/showtimes/" + showtime, schedule()), 404, "http_404");
        problem(call(other, "DELETE", "/showtimes/" + showtime, null), 404, "http_404");
        body(call(owner, "GET", event, null), 200);
    }

    @Test
    void reviewEventAndItsShowtimesRejectEdits() throws Exception {
        String token = approved();
        String event = createEvent(token, EVENT);
        String showtimes = event + "/showtimes";
        String showtime =
                "/showtimes/"
                        + body(call(token, "POST", showtimes, schedule()), 201).path("id").asText();
        assertThat(body(call(token, "POST", event + "/submit", null), 200).path("status").asText())
                .isEqualTo("review");
        problem(call(token, "PATCH", event, EVENT), 409, "event_not_editable");
        problem(call(token, "DELETE", event, null), 409, "event_not_editable");
        problem(call(token, "POST", showtimes, schedule()), 409, "event_not_editable");
        problem(call(token, "PATCH", showtime, schedule()), 409, "event_not_editable");
        problem(call(token, "DELETE", showtime, null), 409, "event_not_editable");
    }

    @Test
    void invalidScheduleIsRejectedAndValidScheduleCanBeUpdatedAndDeleted() throws Exception {
        String token = approved();
        String event = createEvent(token, EVENT);
        String showtimes = event + "/showtimes";
        var invalid = schedule();
        invalid.put("endsAt", invalid.get("startsAt"));
        problem(call(token, "POST", showtimes, invalid), 400, "invalid_schedule");
        invalid = schedule();
        invalid.put("saleStartsAt", invalid.get("saleEndsAt"));
        problem(call(token, "POST", showtimes, invalid), 400, "invalid_schedule");
        invalid = schedule();
        invalid.put("saleEndsAt", invalid.get("endsAt"));
        problem(call(token, "POST", showtimes, invalid), 400, "invalid_schedule");

        var valid = schedule();
        valid.put("saleEndsAt", valid.get("startsAt"));
        var created = body(call(token, "POST", showtimes, valid), 201);
        String showtime = "/showtimes/" + created.path("id").asText();
        body(call(token, "PATCH", event, Map.of("title", "Tiêu đề mới")), 200);
        assertThat(
                        body(call(token, "PATCH", showtime, Map.of("queueEnabled", true)), 200)
                                .path("queueEnabled")
                                .asBoolean())
                .isTrue();
        assertThat(call(token, "DELETE", showtime, null).statusCode()).isEqualTo(204);
        assertThat(body(call(token, "GET", showtimes, null), 200).isEmpty()).isTrue();
        assertThat(call(token, "DELETE", event, null).statusCode()).isEqualTo(204);
    }

    @Test
    void vietnameseSlugIsUniqueAcrossOrganizers() throws Exception {
        var event =
                Map.of(
                        "title",
                        "Đêm trăng " + UUID.randomUUID(),
                        "category",
                        EVENT.get("category"),
                        "description",
                        EVENT.get("description"));
        String first = body(call(approved(), "POST", EVENTS, event), 201).path("slug").asText();
        String second = body(call(approved(), "POST", EVENTS, event), 201).path("slug").asText();
        assertThat(first).startsWith("dem-trang-");
        assertThat(second).isEqualTo(first + "-2");
    }

    @Test
    void uploadChecksMagicAndSizeAndStoresValidImageUnderGeneratedKey() throws Exception {
        String token = approved();
        String event = createEvent(token, EVENT);
        problem(
                upload(token, event, "not a JPEG".getBytes(StandardCharsets.UTF_8)),
                400,
                "upload_invalid");
        problem(upload(token, event, new byte[5 * 1024 * 1024 + 1]), 400, "upload_invalid");

        var updated = body(upload(token, event, PNG), 200);
        URI coverUrl = URI.create(updated.path("coverUrl").asText());
        assertThat(coverUrl.getPath()).matches("/event-covers/event-covers/[0-9a-f-]{36}[.]png");
        UUID id = UUID.fromString(event.substring(event.lastIndexOf('/') + 1));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT cover_url FROM app.events WHERE id = ?", String.class, id))
                .isEqualTo(coverUrl.getPath().substring(BUCKET.length() + 2));
        var stored =
                client.send(
                        HttpRequest.newBuilder(coverUrl).GET().build(),
                        HttpResponse.BodyHandlers.ofByteArray());
        assertThat(stored.statusCode()).isEqualTo(200);
        assertThat(stored.headers().firstValue("Content-Type")).contains("image/png");
        assertThat(stored.body()).containsExactly(PNG);
        assertThat(body(call(token, "GET", event, null), 200).path("coverUrl"))
                .isEqualTo(updated.path("coverUrl"));
    }

    @Test
    void migrationPreservesExistingObjectNamesAndCanRunTwice() throws Exception {
        String event = createEvent(approved(), EVENT);
        UUID id = UUID.fromString(event.substring(event.lastIndexOf('/') + 1));
        String sql =
                new org.springframework.core.io.ClassPathResource(
                                "db/migration/app/V12__cover_keys.sql")
                        .getContentAsString(StandardCharsets.UTF_8);
        jdbc.update(
                "UPDATE app.events SET cover_url = ? WHERE id = ?",
                "https://storage.test/bucket/" + id,
                id);
        jdbc.execute(sql);
        jdbc.execute(sql);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT cover_url FROM app.events WHERE id = ?", String.class, id))
                .isEqualTo(id.toString());
    }

    @Test
    void coverUploadDoesNotKeepDraftLockedAndRejectsAConcurrentStatusChange() throws Exception {
        String token = approved();
        String event = createEvent(token, EVENT);
        UUID id = UUID.fromString(event.substring(event.lastIndexOf('/') + 1));
        var uploaded = new AtomicReference<String>();
        doAnswer(
                        invocation -> {
                            assertThat(TransactionSynchronizationManager.isSynchronizationActive())
                                    .isFalse();
                            uploaded.set((String) invocation.callRealMethod());
                            jdbc.update("UPDATE app.events SET status = 'review' WHERE id = ?", id);
                            return uploaded.get();
                        })
                .when(covers)
                .store(any(), any(), any());

        problem(upload(token, event, PNG), 409, "event_not_editable");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT cover_url FROM app.events WHERE id = ?", String.class, id))
                .isNull();
        var discarded =
                client.send(
                        HttpRequest.newBuilder(URI.create(uploaded.get())).GET().build(),
                        HttpResponse.BodyHandlers.discarding());
        assertThat(discarded.statusCode()).isIn(403, 404);
    }

    @Test
    void devOrganizerSeedIsAbsentUnderTestProfile() {
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM app.users WHERE email ="
                                        + " 'organizer@vehub.local'",
                                Integer.class))
                .isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM app.events WHERE slug = 'hoi-thao-sang-tao'",
                                Integer.class))
                .isZero();
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO app.users (id, email, role) VALUES (?, ?, 'buyer')",
                id,
                id + "@example.test");
        return id;
    }

    private String approved() throws Exception {
        String token = jwt.issue(user(), "buyer");
        UUID organizer =
                UUID.fromString(
                        body(call(token, "POST", ORGANIZERS, Map.of("name", "BTC thử nghiệm")), 201)
                                .path("id")
                                .asText());
        jdbc.update("UPDATE app.organizers SET status = 'approved' WHERE id = ?", organizer);
        return token;
    }

    private String createEvent(String token, Map<String, String> event) throws Exception {
        return EVENTS + "/" + body(call(token, "POST", EVENTS, event), 201).path("id").asText();
    }

    private Map<String, Object> schedule() {
        return new java.util.HashMap<>(
                Map.of(
                        "venue", Map.of("name", "Nhà hát", "address", "1 Lê Lợi", "city", "Huế"),
                        "startsAt", "2030-01-02T12:00:00Z",
                        "endsAt", "2030-01-02T14:00:00Z",
                        "saleStartsAt", "2030-01-01T12:00:00Z",
                        "saleEndsAt", "2030-01-02T11:00:00Z",
                        "queueEnabled", false));
    }

    private HttpResponse<String> upload(String token, String event, byte[] bytes) throws Exception {
        String boundary = "test-" + UUID.randomUUID();
        var multipart = new ByteArrayOutputStream();
        multipart.write(
                ("--"
                                + boundary
                                + "\r\n"
                                + "Content-Disposition: form-data; name=\"file\";"
                                + " filename=\"cover.jpg\"\r\n"
                                + "Content-Type: image/jpeg\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
        multipart.write(bytes);
        multipart.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));

        return client.send(
                request(token, event + "/cover")
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(multipart.toByteArray()))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> call(String token, String method, String endpoint, Object payload)
            throws Exception {
        var builder = request(token, endpoint);
        var requestBody = HttpRequest.BodyPublishers.noBody();
        if (payload != null) {
            builder.header("Content-Type", "application/json");
            requestBody = HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload));
        }
        return client.send(
                builder.method(method, requestBody).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String token, String endpoint) {
        return HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + "/api/v1/org" + endpoint))
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString());
    }

    private JsonNode body(HttpResponse<String> response, int status) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return json.readTree(response.body());
    }

    private void problem(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(body(response, status).path("code").asText()).isEqualTo(code);
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
                .startsWith("application/problem+json");
    }
}
