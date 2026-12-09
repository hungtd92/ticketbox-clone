package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.dockerjava.api.model.PortBinding;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.yaml.snakeyaml.Yaml;
import vn.ticketbox.platform.redis.RedisLeaseLock;
import vn.ticketbox.platform.security.JwtIssuer;

@Testcontainers
@ActiveProfiles("test")
@DirtiesContext
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "jobrunr.background-job-server.enabled=true")
class SearchIT {
    // Friday in UTC, Saturday in Vietnam.
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2027-07-02T18:00:00Z");
    private static final String KEY = "ticketbox-search-test";
    private static final String REINDEX = "/admin/search/reindex";
    private static final UUID ORGANIZER = UUID.randomUUID();
    private static final UUID DALAT = UUID.randomUUID();
    private static final UUID HANOI = UUID.randomUUID();

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7").withExposedPorts(6379);

    // Docker may assign a new dynamic mapping when the same container is started again.
    private static final int MEILI_PORT = freePort();

    @Container
    private static final GenericContainer<?> MEILI =
            new GenericContainer<>(searchImage())
                    .withEnv("MEILI_MASTER_KEY", KEY)
                    .withEnv("MEILI_NO_ANALYTICS", "true")
                    .withExposedPorts(7700)
                    .withCreateContainerCmdModifier(
                            command ->
                                    command.getHostConfig()
                                            .withPortBindings(
                                                    PortBinding.parse(MEILI_PORT + ":7700")))
                    .waitingFor(Wait.forHttp("/health"));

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
                "ticketbox.search.url",
                () -> "http://%s:%d".formatted(MEILI.getHost(), MEILI.getMappedPort(7700)));
        registry.add("ticketbox.search.key", () -> KEY);
    }

    private static int freePort() {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot reserve a Meilisearch test port", ex);
        }
    }

    private static DockerImageName searchImage() {
        try (var yaml =
                Files.newBufferedReader(Path.of(System.getProperty("ticketbox.compose.file")))) {
            Map<?, ?> compose = new Yaml().load(yaml);
            var services = (Map<?, ?>) compose.get("services");
            var meili = (Map<?, ?>) services.get("meilisearch");
            return DockerImageName.parse((String) meili.get("image"));
        } catch (IOException ex) {
            throw new UncheckedIOException(
                    "Cannot read the pinned Meilisearch image from Compose", ex);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {
        @Bean
        @Primary
        Clock searchClock() {
            return Clock.fixed(NOW.toInstant(), ZoneOffset.UTC);
        }
    }

    @Autowired private vn.ticketbox.inventory.api.InventoryPort inventory;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private JwtIssuer jwt;
    @MockitoSpyBean private RedisLeaseLock indexLock;
    @LocalServerPort private int port;
    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void publishesSearchableEventsAndRebuildsWithoutDuplicates() throws Exception {
        doAnswer(
                        invocation -> {
                            assertThat(TransactionSynchronizationManager.isSynchronizationActive())
                                    .isFalse();
                            return invocation.callRealMethod();
                        })
                .when(indexLock)
                .run(eq("catalog-search"), any());
        jdbc.update(
                "INSERT INTO app.organizers (id, name, status) VALUES (?, 'Đồi Gió', 'approved')",
                ORGANIZER);
        venue(DALAT, "Sân khấu Mây", "Đà Lạt");
        venue(HANOI, "Nhà hát", "Hà Nội");
        UUID actor = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO app.users (id, email, name, role) VALUES (?,"
                        + " 'search-admin@example.test', 'Admin', 'admin')",
                actor);
        String admin = jwt.issue(actor, "admin");
        String buyer = jwt.issue(UUID.randomUUID(), "buyer");

        UUID music =
                event("weekend-music", "Đêm Nhạc", "Nhạc sống", "draft", DALAT, NOW.plusHours(4));
        UUID workshop =
                event("month-workshop", "Workshop", "Hội thảo", "review", HANOI, NOW.plusDays(5));
        event("seeded-music", "Hòa âm", "Nhạc sống", "published", DALAT, NOW.plusHours(8));
        event("draft-music", "Nhạc nháp", "Nhạc sống", "draft", DALAT, NOW.plusHours(8));
        event("pending-music", "Nhạc chờ duyệt", "Nhạc sống", "review", DALAT, NOW.plusHours(8));

        var musicShowtime =
                jdbc.queryForObject(
                        "SELECT id FROM app.showtimes WHERE event_id = ?", UUID.class, music);
        var settings =
                ticketbox.inventory.v1.TicketTypeSettings.newBuilder()
                        .setName("Phổ thông")
                        .setPrice(100000)
                        .setTotalQty(0)
                        .setMaxPerOrder(1)
                        .setSaleStartsAt(
                                com.google.protobuf.Timestamp.newBuilder()
                                        .setSeconds(NOW.minusHours(1).toEpochSecond()))
                        .setSaleEndsAt(
                                com.google.protobuf.Timestamp.newBuilder()
                                        .setSeconds(NOW.plusHours(1).toEpochSecond()));
        var ticket =
                inventory
                        .createTicketType(
                                ticketbox.inventory.v1.CreateTicketTypeRequest.newBuilder()
                                        .setShowtimeId(musicShowtime.toString())
                                        .setRequestId("search-create")
                                        .setSettings(settings)
                                        .build())
                        .getItem();
        inventory.updateTicketType(
                ticketbox.inventory.v1.UpdateTicketTypeRequest.newBuilder()
                        .setShowtimeId(musicShowtime.toString())
                        .setTicketTypeId(ticket.getId())
                        .setRequestId("search-update")
                        .setSettings(
                                ticketbox.inventory.v1.TicketTypeSettings.newBuilder()
                                        .setPrice(500000))
                        .build());
        jdbc.update("UPDATE app.events SET status = 'review' WHERE id = ?", music);

        assertThat(post("/admin/events/" + music + "/approve", admin).statusCode()).isEqualTo(204);
        assertThat(post("/admin/events/" + workshop + "/approve", admin).statusCode())
                .isEqualTo(204);
        await().atMost(Duration.ofSeconds(15))
                .untilAsserted(
                        () -> {
                            assertSlugs("?q=nhac", "weekend-music");
                            assertSlugs("?price=500k_1m", "weekend-music");
                            assertSlugs("?price=under_500k");
                            assertThat(search("?price=500k_1m").at("/items/0/minPrice").asLong())
                                    .isEqualTo(500000);
                            assertThat(search("?price=500k_1m").at("/items/0/soldOut").asBoolean())
                                    .isTrue();
                            assertSlugs("?q=da+lat", "weekend-music");
                            assertSlugs("?q=doi+gio", "weekend-music", "month-workshop");
                            assertThat(
                                            search("?q=nhac")
                                                    .path("items")
                                                    .get(0)
                                                    .path("saleStatus")
                                                    .asText())
                                    .isEqualTo("on_sale");
                        });

        assertThat(post(REINDEX, null).statusCode()).isEqualTo(401);
        assertThat(post(REINDEX, buyer).statusCode()).isEqualTo(403);
        assertThat(post(REINDEX, admin).statusCode()).isEqualTo(202);
        assertThat(post(REINDEX, admin).statusCode()).isEqualTo(202);
        await().atMost(Duration.ofSeconds(15))
                .untilAsserted(
                        () -> {
                            assertThat(
                                            jdbc.queryForObject(
                                                    """
SELECT count(*) FROM app.event_publication
WHERE listener_id LIKE '%SearchIndexer.onSearchReindexRequested%'
  AND completion_date IS NOT NULL
""",
                                                    Integer.class))
                                    .isEqualTo(2);
                            assertThat(
                                            jdbc.queryForObject(
                                                    """
SELECT count(*) FROM app.audit_logs
WHERE action = 'reindex' AND target_type = 'search' AND actor_user_id = ?
""",
                                                    Integer.class,
                                                    actor))
                                    .isEqualTo(2);
                            assertSlugs("", "weekend-music", "seeded-music", "month-workshop");
                        });

        assertSlugs("?category=" + encode("Hội thảo"), "month-workshop");
        assertSlugs("?city=" + encode("Đà Lạt"), "weekend-music", "seeded-music");
        assertSlugs("?when=weekend", "weekend-music", "seeded-music");
        assertSlugs("?when=month&city=" + encode("Hà Nội"), "month-workshop");
        assertSlugs("?when=month&category=" + encode("Nhạc sống") + "&city=" + encode("Hà Nội"));
        assertThat(search("?page=2&limit=1").path("total").asLong()).isEqualTo(3);
        assertThat(search("?page=2&limit=1").path("items").get(0).path("slug").asText())
                .isEqualTo("seeded-music");

        UUID offline = event("after-outage", "Phục hồi", "Khác", "review", HANOI, NOW.plusDays(40));
        var docker = DockerClientFactory.instance().client();
        String containerId = MEILI.getContainerId();
        docker.stopContainerCmd(containerId).withTimeout(3).exec();
        try {
            assertThat(body(get("/search?q=phuc+hoi"), 503).path("code").asText())
                    .isEqualTo("search_unavailable");
            assertThat(post("/admin/events/" + offline + "/approve", admin).statusCode())
                    .isEqualTo(204);
            assertThat(body(get("/events/after-outage"), 200).path("slug").asText())
                    .isEqualTo("after-outage");
            await().atMost(Duration.ofSeconds(10))
                    .untilAsserted(
                            () ->
                                    assertThat(
                                                    jdbc.queryForObject(
                                                            """
SELECT count(*) FROM app.event_publication
WHERE listener_id LIKE '%SearchIndexer.onEventReviewed%'
  AND serialized_event::jsonb ->> 'targetId' = ?
  AND completion_date IS NULL
""",
                                                            Integer.class, offline.toString()))
                                            .isEqualTo(1));
        } finally {
            docker.startContainerCmd(containerId).exec();
        }
        await().atMost(Duration.ofSeconds(50))
                .untilAsserted(() -> assertSlugs("?q=phuc+hoi", "after-outage"));
        assertSlugs("?when=month", "weekend-music", "seeded-music", "month-workshop");
    }

    private void venue(UUID id, String name, String city) {
        jdbc.update(
                "INSERT INTO app.venues (id, name, address, city) VALUES (?, ?, 'Test', ?)",
                id,
                name,
                city);
    }

    private UUID event(
            String slug,
            String title,
            String category,
            String status,
            UUID venue,
            OffsetDateTime starts) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
INSERT INTO app.events (id, organizer_id, slug, title, category, description, status)
VALUES (?, ?, ?, ?, ?, 'Test', ?)
""",
                id,
                ORGANIZER,
                slug,
                title,
                category,
                status);
        jdbc.update(
                """
                INSERT INTO app.showtimes (id, event_id, venue_id, starts_at, ends_at,
                    sale_starts_at, sale_ends_at, queue_enabled)
                VALUES (?, ?, ?, ?, ?, ?, ?, false)
                """,
                UUID.randomUUID(),
                id,
                venue,
                starts,
                starts.plusHours(2),
                NOW.minusHours(1),
                starts.minusMinutes(15));
        return id;
    }

    private void assertSlugs(String query, String... slugs) throws Exception {
        JsonNode page = search(query);
        assertThat(
                        StreamSupport.stream(page.path("items").spliterator(), false)
                                .map(item -> item.path("slug").asText()))
                .containsExactlyInAnyOrder(slugs);
        assertThat(page.path("total").asLong()).isEqualTo(slugs.length);
    }

    private JsonNode search(String query) throws Exception {
        return body(get("/search" + query), 200);
    }

    private JsonNode body(HttpResponse<String> response, int status) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return json.readTree(response.body());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String token) throws Exception {
        var request = request(path).header("Idempotency-Key", UUID.randomUUID().toString());
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return client.send(
                request.POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
                .timeout(Duration.ofSeconds(8));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
