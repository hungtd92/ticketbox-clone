package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ticketbox.inventory.v1.ConfirmRequest;
import ticketbox.inventory.v1.CreateTicketTypeRequest;
import ticketbox.inventory.v1.GetAvailabilityRequest;
import ticketbox.inventory.v1.SetShowtimesBookableRequest;
import ticketbox.inventory.v1.TicketTypeSettings;
import vn.ticketbox.inventory.api.InventoryEvents.HoldReleased;
import vn.ticketbox.inventory.api.InventoryEvents.ReleaseReason;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.ordering.OrderService;
import vn.ticketbox.ordering.OrderStatus;
import vn.ticketbox.platform.security.JwtIssuer;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "ticketbox.hold-ttl=8s",
            "ticketbox.hold-sweep-interval=5s",
            "jobrunr.background-job-server.enabled=true",
            "jobrunr.background-job-server.poll-interval-in-seconds=5",
            "ticketbox.payment.mock-base-url=https://payments.example.test/"
        })
class OrderingIT {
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

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private JwtIssuer tokens;
    @Autowired private InventoryPort inventory;
    @Autowired private OrderService orders;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private TransactionTemplate transaction;
    @LocalServerPort private int port;

    private final HttpClient http = HttpClient.newHttpClient();
    private final UUID buyer = UUID.randomUUID();
    private final UUID showtime = UUID.randomUUID();

    @Test
    void createsPendingOrderWithBuyerOnlyAccessAndHoldDeadline() throws Exception {
        var ticket = ticket(350_000, 5);
        var hold = hold(buyer, ticket, 2);
        String holdId = hold.path("holdId").asText();
        String key = key();
        problem(create(UUID.randomUUID(), holdId, key), 404, "hold_not_found");
        problem(create(null, holdId, key), 401, "http_401");
        assertThat(create(buyer, holdId, null).statusCode()).isEqualTo(400);
        var order = body(create(buyer, holdId, key), 201);
        String orderId = order.path("orderId").asText();
        assertThat(order.path("status").asText()).isEqualTo("pending");
        assertThat(order.path("subtotal").asLong()).isEqualTo(700_000);
        assertThat(order.path("discount").asLong()).isZero();
        assertThat(order.path("fee").asLong()).isZero();
        assertThat(order.path("total").asLong()).isEqualTo(700_000);
        assertThat(order.path("expiresAt")).isEqualTo(hold.path("expiresAt"));
        assertThat(order.path("paymentUrl").asText())
                .isEqualTo("https://payments.example.test/pay/" + orderId);
        assertThat(order.path("items").size()).isOne();
        assertThat(order.path("items").get(0))
                .isEqualTo(
                        json.readTree(
                                """
                                {"ticketTypeId":"%s","name":"Standard","qty":2,"unitPrice":350000}
                                """
                                        .formatted(ticket)));
        assertThat(body(get(buyer, orderId), 200)).isEqualTo(order);
        problem(get(UUID.randomUUID(), orderId), 404, "order_not_found");
    }

    @Test
    void E5_twentyConcurrentRetriesCreateOneOrderAndBindAlternateKey() throws Exception {
        var ticket = ticket(0, 5);
        String holdId = hold(buyer, ticket, 1).path("holdId").asText();
        String key = key();
        String orderId;
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = new ArrayList<Future<HttpResponse<String>>>();
            for (int i = 0; i < 20; i++) {
                futures.add(
                        executor.submit(
                                () -> {
                                    start.await();
                                    return create(buyer, holdId, key);
                                }));
            }
            start.countDown();
            var first = body(futures.getFirst().get(15, TimeUnit.SECONDS), 201);
            orderId = first.path("orderId").asText();
            assertThat(first.path("total").asLong()).isZero();
            assertThat(first.path("paymentUrl").asText()).endsWith("/pay/" + orderId);
            for (var future : futures) {
                assertThat(body(future.get(15, TimeUnit.SECONDS), 201)).isEqualTo(first);
            }
        }
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM app.orders WHERE hold_id = ?",
                                Long.class,
                                UUID.fromString(holdId)))
                .isEqualTo(1L);
        String alternate = key();
        assertThat(body(create(buyer, holdId, alternate), 201).path("orderId").asText())
                .isEqualTo(orderId);
        String differentHold = UUID.randomUUID().toString();
        problem(create(buyer, differentHold, key), 409, "idempotency_conflict");
        problem(create(buyer, differentHold, alternate), 409, "idempotency_conflict");
    }

    @Test
    void jobRunrExpiresOrderAndPreventsNewOrderForExpiredHold() throws Exception {
        var hold = hold(buyer, ticket(100_000, 5), 1);
        String holdId = hold.path("holdId").asText();
        String key = key();
        String orderId = body(create(buyer, holdId, key), 201).path("orderId").asText();
        awaitStatus(orderId, "expired");
        problem(create(buyer, holdId, key()), 409, "hold_expired");
        assertThat(body(create(buyer, holdId, key), 201).path("orderId").asText())
                .isEqualTo(orderId);
    }

    @Test
    void deleteCancelsOrderAndDuplicateReleaseLeavesStatusAndTimestampUnchanged() throws Exception {
        String holdId = hold(buyer, ticket(100_000, 5), 1).path("holdId").asText();
        String orderId = body(create(buyer, holdId, key()), 201).path("orderId").asText();
        assertThat(send(buyer, "DELETE", "/holds/" + holdId, null, null).statusCode())
                .isEqualTo(204);
        awaitStatus(orderId, "cancelled");
        String updated = updatedAt(orderId);
        var duplicate = new HoldReleased(UUID.fromString(holdId), ReleaseReason.cancelled);
        transaction.executeWithoutResult(tx -> events.publishEvent(duplicate));
        transaction.executeWithoutResult(tx -> events.publishEvent(duplicate));
        await(
                () ->
                        assertThat(
                                        jdbc.queryForObject(
                                                """
SELECT count(*) FROM app.event_publication
WHERE serialized_event LIKE ? AND completion_date IS NOT NULL
""",
                                                Long.class,
                                                "%" + holdId + "%"))
                                .isGreaterThanOrEqualTo(3));
        assertThat(updatedAt(orderId)).isEqualTo(updated);
        assertThat(body(get(buyer, orderId), 200).path("status").asText()).isEqualTo("cancelled");
        problem(create(buyer, holdId, key()), 409, "hold_expired");
    }

    @Test
    void rejectsReleasedHoldWithoutAnOrder() throws Exception {
        String holdId = hold(buyer, ticket(100_000, 5), 1).path("holdId").asText();
        assertThat(send(buyer, "DELETE", "/holds/" + holdId, null, null).statusCode())
                .isEqualTo(204);
        problem(create(buyer, holdId, key()), 409, "hold_expired");
    }

    @Test
    void E6_paidQuantityCountsAndRejectedHoldReturnsToInventory() throws Exception {
        String ticket = ticket(100_000, 3);
        String first = hold(buyer, ticket, 2).path("holdId").asText();
        String orderId = body(create(buyer, first, key()), 201).path("orderId").asText();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var transitions = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 2; i++) {
                transitions.add(
                        executor.submit(
                                () -> {
                                    start.await();
                                    try {
                                        orders.transition(
                                                UUID.fromString(orderId),
                                                OrderStatus.pending,
                                                OrderStatus.paid);
                                        return true;
                                    } catch (vn.ticketbox.platform.error.BusinessException e) {
                                        assertThat(e.code()).isEqualTo("invalid_state_transition");
                                        return false;
                                    }
                                }));
            }
            start.countDown();
            assertThat(transitions.getFirst().get(10, TimeUnit.SECONDS))
                    .isNotEqualTo(transitions.getLast().get(10, TimeUnit.SECONDS));
        }
        inventory.confirm(ConfirmRequest.newBuilder().setHoldId(first).setRequestId(key()).build());
        String second = hold(buyer, ticket, 2).path("holdId").asText();
        assertThat(available(ticket)).isEqualTo(6);
        problem(create(buyer, second, key()), 400, "limit_exceeded");
        assertThat(available(ticket)).isEqualTo(8);
        problem(create(buyer, second, key()), 409, "hold_expired");
        assertThat(body(get(buyer, orderId), 200).path("status").asText()).isEqualTo("paid");
    }

    private String updatedAt(String orderId) {
        return jdbc.queryForObject(
                "SELECT updated_at::text FROM app.orders WHERE id = ?",
                String.class,
                UUID.fromString(orderId));
    }

    private void awaitStatus(String orderId, String status) throws Exception {
        await(
                () ->
                        assertThat(body(get(buyer, orderId), 200).path("status").asText())
                                .isEqualTo(status));
    }

    private static void await(CheckedAssertion assertion) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (true) {
            try {
                assertion.run();
                return;
            } catch (AssertionError failure) {
                if (System.nanoTime() >= deadline) {
                    throw failure;
                }
                Thread.sleep(100);
            }
        }
    }

    @FunctionalInterface
    private interface CheckedAssertion {
        void run() throws Exception;
    }

    private int available(String ticket) {
        return inventory
                .getAvailability(
                        GetAvailabilityRequest.newBuilder()
                                .setShowtimeId(showtime.toString())
                                .build())
                .getItemsList()
                .stream()
                .filter(type -> type.getTicketTypeId().equals(ticket))
                .findFirst()
                .orElseThrow()
                .getRemaining();
    }

    private String ticket(long price, int max) {
        var now = Instant.now();
        var result =
                inventory.createTicketType(
                        CreateTicketTypeRequest.newBuilder()
                                .setShowtimeId(showtime.toString())
                                .setRequestId(key())
                                .setSettings(
                                        TicketTypeSettings.newBuilder()
                                                .setName("Standard")
                                                .setPrice(price)
                                                .setTotalQty(10)
                                                .setMaxPerOrder(max)
                                                .setSaleStartsAt(
                                                        com.google.protobuf.Timestamp.newBuilder()
                                                                .setSeconds(
                                                                        now.minusSeconds(60)
                                                                                .getEpochSecond()))
                                                .setSaleEndsAt(
                                                        com.google.protobuf.Timestamp.newBuilder()
                                                                .setSeconds(
                                                                        now.plusSeconds(600)
                                                                                .getEpochSecond())))
                                .build());
        inventory.setShowtimesBookable(
                SetShowtimesBookableRequest.newBuilder()
                        .addShowtimeId(showtime.toString())
                        .build());
        return result.getItem().getId();
    }

    private JsonNode hold(UUID user, String ticket, int qty) throws Exception {
        return body(
                send(
                        user,
                        "POST",
                        "/holds",
                        key(),
                        """
                        {"showtimeId":"%s","items":[{"ticketTypeId":"%s","qty":%d}]}
                        """
                                .formatted(showtime, ticket, qty)),
                201);
    }

    private HttpResponse<String> create(UUID user, String hold, String key) throws Exception {
        return send(user, "POST", "/orders", key, "{\"holdId\":\"" + hold + "\"}");
    }

    private HttpResponse<String> get(UUID user, String order) throws Exception {
        return send(user, "GET", "/orders/" + order, null, null);
    }

    private HttpResponse<String> send(UUID user, String verb, String path, String key, String body)
            throws Exception {
        var request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
                        .timeout(Duration.ofSeconds(15));
        if (user != null) {
            request.header("Authorization", "Bearer " + tokens.issue(user, "buyer"));
        }
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        return http.send(
                request.method(
                                verb,
                                body == null
                                        ? HttpRequest.BodyPublishers.noBody()
                                        : HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode body(HttpResponse<String> response, int status) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return json.readTree(response.body());
    }

    private void problem(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(body(response, status).path("code").asText()).isEqualTo(code);
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }
}
