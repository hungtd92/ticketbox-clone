package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PublicCatalogIT {
    // Friday afternoon UTC is already Saturday in Vietnam.
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2027-07-02T18:00:00Z");
    private static final UUID ORGANIZER = UUID.randomUUID();
    private static final UUID HANOI = UUID.randomUUID();
    private static final UUID SAIGON = UUID.randomUUID();

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7").withExposedPorts(6379);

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

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedCatalogClock() {
            return Clock.fixed(NOW.toInstant(), ZoneOffset.UTC);
        }
    }

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    private vn.ticketbox.inventory.api.InventoryPort inventory;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @LocalServerPort private int port;
    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void seed() {
        jdbc.update("DELETE FROM app.events WHERE organizer_id = ?", ORGANIZER);
        jdbc.update(
                "INSERT INTO app.organizers (id, name, status) VALUES (?, 'BTC công khai',"
                        + " 'approved') ON CONFLICT DO NOTHING",
                ORGANIZER);
        jdbc.update(
                """
                INSERT INTO app.venues (id, name, address, city)
                VALUES (?, 'Nhà hát Hà Nội', '1 Tràng Tiền', 'Hà Nội'),
                       (?, 'Nhà hát Thành phố', '7 Lam Sơn', 'TP. Hồ Chí Minh')
                ON CONFLICT DO NOTHING
                """,
                HANOI,
                SAIGON);
        var upcoming = event("upcoming", "music", "published");
        show(upcoming, HANOI, "2027-07-03T17:00:00Z", NOW.plusHours(2), NOW.plusHours(10), true);
        show(upcoming, SAIGON, "2027-07-05T17:00:00Z", NOW, NOW.plusDays(2), false);
        show(
                event("selling", "music", "published"),
                HANOI,
                "2027-07-04T16:59:59Z",
                NOW,
                NOW.plusHours(12),
                false);
        show(
                event("closed", "theatre", "published"),
                SAIGON,
                "2027-07-04T17:00:00Z",
                NOW.minusDays(2),
                NOW,
                false);
        show(
                event("next-month", "music", "published"),
                HANOI,
                "2027-07-31T17:00:00Z",
                NOW,
                NOW.plusDays(10),
                false);
        for (var state : List.of("draft", "review", "cancelled")) {
            show(
                    event(state, "music", state),
                    HANOI,
                    "2027-07-02T19:00:00Z",
                    NOW.minusDays(1),
                    NOW,
                    false);
        }
    }

    @Test
    void E11_onlyPublishedEventsAppearAndHiddenSlugsReturn404() throws Exception {
        assertThat(slugs(body(get(""))))
                .containsExactly("upcoming", "selling", "closed", "next-month");
        for (var slug : List.of("draft", "review", "cancelled", "unknown")) {
            var response = get("/" + slug);
            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(body(response).path("code").asText()).isEqualTo("http_404");
        }
        var featured = get("/featured");
        assertThat(body(featured).path("slug").asText()).isEqualTo("upcoming");
        assertCache(featured);
    }

    @Test
    void filtersUseMatchingShowtimesAndVietnameseCalendarBoundaries() throws Exception {
        assertThat(slugs(body(get("?category=music&when=weekend"))))
                .containsExactly("upcoming", "selling");
        assertThat(slugs(body(get("?when=month"))))
                .containsExactly("upcoming", "selling", "closed");
        assertThat(slugs(body(get("?city=TP.%20H%E1%BB%93%20Ch%C3%AD%20Minh"))))
                .containsExactly("closed", "upcoming");
        assertThat(slugs(body(get("?city=TP.%20H%E1%BB%93%20Ch%C3%AD%20Minh&when=weekend"))))
                .isEmpty();
        assertThat(get("?when=tomorrow").statusCode()).isEqualTo(400);
    }

    @Test
    void cursorPagesHaveNoGapsOrDuplicatesAndListIsCacheable() throws Exception {
        // Create a tie on the page boundary to exercise the slug tie-breaker.
        show(
                event("upcoming-a", "music", "published"),
                HANOI,
                "2027-07-03T17:00:00Z",
                NOW,
                NOW.plusHours(12),
                false);
        var response = get("?limit=1");
        assertCache(response);
        var first = body(response);
        assertThat(slugs(first)).containsExactly("upcoming");
        var second = body(get("?limit=2&cursor=" + first.path("nextCursor").asText()));
        assertThat(slugs(second)).containsExactly("upcoming-a", "selling");
        var third = body(get("?limit=2&cursor=" + second.path("nextCursor").asText()));
        assertThat(slugs(third)).containsExactly("closed", "next-month");
        assertThat(third.path("nextCursor").isNull()).isTrue();
        assertThat(get("?cursor=invalid").statusCode()).isEqualTo(400);
        assertThat(get("?limit=49").statusCode()).isEqualTo(400);
    }

    @Test
    void detailUsesOrganizerNameAndSalesRespectOpeningAndClosingInstants() throws Exception {
        var response = get("/upcoming");
        assertCache(response);
        var detail = body(response);
        assertThat(detail.path("organizerName").asText()).isEqualTo("BTC công khai");
        assertThat(detail.path("venue").path("city").asText()).isEqualTo("Hà Nội");
        assertThat(detail.path("coverUrl").isNull()).isTrue();
        assertThat(detail.path("showtimes").size()).isEqualTo(2);
        assertThat(detail.at("/showtimes/0/queueEnabled").asBoolean()).isTrue();
        assertThat(detail.at("/showtimes/0/saleStatus").asText()).isEqualTo("upcoming_sale");
        assertThat(detail.at("/showtimes/1/saleStatus").asText()).isEqualTo("on_sale");
        var list = body(get(""));
        assertThat(Instant.parse(list.at("/items/0/saleStartsAt").asText()))
                .isEqualTo(NOW.plusHours(2).toInstant());
        assertThat(list.at("/items/1/saleStatus").asText()).isEqualTo("on_sale");
        assertThat(list.at("/items/2/saleStatus").asText()).isEqualTo("sale_ended");
    }

    @Test
    void filtersPriceAndFetchesAllUpcomingStockOncePerPage() throws Exception {
        jdbc.update("UPDATE app.events SET min_price = 0 WHERE slug = 'upcoming'");
        jdbc.update("UPDATE app.events SET min_price = 500000 WHERE slug = 'selling'");
        assertThat(slugs(body(get("?price=500k_1m")))).containsExactly("selling");
        org.mockito.Mockito.clearInvocations(inventory);
        var page = body(get("?price=free"));
        assertThat(slugs(page)).containsExactly("upcoming");
        assertThat(page.at("/items/0/minPrice").asLong()).isZero();
        assertThat(page.at("/items/0/soldOut").asBoolean()).isTrue();
        var request =
                org.mockito.ArgumentCaptor.forClass(
                        ticketbox.inventory.v1.GetAvailabilitySummaryRequest.class);
        org.mockito.Mockito.verify(inventory).getAvailabilitySummary(request.capture());
        assertThat(request.getValue().getShowtimeIdCount()).isEqualTo(2);
    }

    private UUID event(String slug, String category, String status) {
        var id = UUID.randomUUID();
        jdbc.update(
                """
INSERT INTO app.events (id, organizer_id, slug, title, category, description, status)
VALUES (?, ?, ?, ?, ?, 'Giới thiệu', ?)
""",
                id,
                ORGANIZER,
                slug,
                slug,
                category,
                status);
        return id;
    }

    private void show(
            UUID event,
            UUID venue,
            String start,
            OffsetDateTime open,
            OffsetDateTime close,
            boolean queue) {
        var starts = OffsetDateTime.parse(start);
        jdbc.update(
                """
INSERT INTO app.showtimes
    (id, event_id, venue_id, starts_at, ends_at, sale_starts_at, sale_ends_at, queue_enabled)
VALUES (?, ?, ?, ?, ?, ?, ?, ?)
""",
                UUID.randomUUID(),
                event,
                venue,
                starts,
                starts.plusHours(2),
                open,
                close,
                queue);
    }

    private HttpResponse<String> get(String suffix) throws IOException, InterruptedException {
        var request =
                HttpRequest.newBuilder(
                                URI.create("http://localhost:" + port + "/api/v1/events" + suffix))
                        .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode body(HttpResponse<String> response) throws IOException {
        return json.readTree(response.body());
    }

    private static List<String> slugs(JsonNode page) {
        return StreamSupport.stream(page.path("items").spliterator(), false)
                .map(item -> item.path("slug").asText())
                .toList();
    }

    private static void assertCache(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("public, max-age=30");
    }
}
