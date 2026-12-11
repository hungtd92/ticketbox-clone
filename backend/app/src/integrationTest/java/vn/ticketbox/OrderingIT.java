package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.jobrunr.server.BackgroundJobServer;
import org.jobrunr.storage.StorageProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.HtmlUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ticketbox.inventory.v1.ConfirmRequest;
import ticketbox.inventory.v1.CreateTicketTypeRequest;
import ticketbox.inventory.v1.GetAvailabilityRequest;
import ticketbox.inventory.v1.SetShowtimesBookableRequest;
import ticketbox.inventory.v1.TicketTypeSettings;
import ticketbox.queue.v1.ConfigureShowtimeRequest;
import ticketbox.queue.v1.JoinRequest;
import vn.ticketbox.auth.AuthService;
import vn.ticketbox.inventory.api.InventoryEvents.HoldReleased;
import vn.ticketbox.inventory.api.InventoryEvents.ReleaseReason;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.inventory.internal.InventoryJobs;
import vn.ticketbox.ordering.OrderDashboardService;
import vn.ticketbox.ordering.OrderEvents.ConfirmedItem;
import vn.ticketbox.ordering.OrderEvents.OrderConfirmed;
import vn.ticketbox.ordering.OrderService;
import vn.ticketbox.ordering.OrderStatus;
import vn.ticketbox.platform.crypto.MockPaymentSignature;
import vn.ticketbox.platform.observability.MetricNames;
import vn.ticketbox.platform.security.JwtIssuer;
import vn.ticketbox.queue.api.QueuePort;
import vn.ticketbox.queue.internal.QueueAdmitScheduler;
import vn.ticketbox.ticketing.TicketsIssued;

@Testcontainers
@AutoConfigureObservability
@ActiveProfiles("test")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "ticketbox.hold-ttl=8s",
            // Exercise idempotent retries and expiry polling through the ordering service.
            "ticketbox.ratelimit.orders-user=1000",
            "ticketbox.ratelimit.holds-user=1000",
            "ticketbox.ratelimit.default-ip=10000",
            "ticketbox.hold-sweep-interval=5s",
            "jobrunr.background-job-server.enabled=true",
            "jobrunr.background-job-server.poll-interval-in-seconds=5",
            "ticketbox.payment.mock-base-url=https://payments.example.test/",
            "WEB_BASE_URL=http://127.0.0.1:3000",
            "MOCK_PAYMENT_SECRET=test-payment-secret"
        })
class OrderingIT {
    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7").withExposedPorts(6379);

    @Container
    private static final GenericContainer<?> MAILPIT =
            new GenericContainer<>("axllent/mailpit:v1.34").withExposedPorts(1025, 8025);

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        AuthTestKeys.configure(registry);
        registry.add("spring.mail.host", MAILPIT::getHost);
        registry.add("spring.mail.port", () -> MAILPIT.getMappedPort(1025));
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
    @MockitoSpyBean private InventoryPort inventory;
    @MockitoSpyBean private OrderDashboardService dashboardOrders;
    @MockitoSpyBean private AuthService auth;
    @MockitoSpyBean private JavaMailSender mailSender;
    @Autowired private IncompleteEventPublications publications;
    @Autowired private OrderService orders;
    @Autowired private InventoryJobs expiryJobs;
    @Autowired private BackgroundJobServer jobServer;
    @Autowired private StorageProvider jobStorage;
    @Autowired private HikariDataSource dataSource;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private TransactionTemplate transaction;
    @LocalServerPort private int port;
    @LocalManagementPort private int managementPort;
    @Autowired private QueuePort queue;
    @Autowired private QueueAdmitScheduler admissions;
    @Autowired private StringRedisTemplate redis;

    private final HttpClient http = HttpClient.newHttpClient();
    private final UUID buyer = UUID.randomUUID();
    private final UUID showtime = UUID.randomUUID();
    private final UUID organizer = UUID.randomUUID();

    @BeforeEach
    void ticketDeliveryFixtures() {
        UUID venue = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO app.users (id, email, role) VALUES (?, ?, 'buyer')",
                buyer,
                email(buyer));
        jdbc.update(
                "INSERT INTO app.organizers (id, name, status) VALUES (?, 'Organizer', 'approved')",
                organizer);
        jdbc.update(
                "INSERT INTO app.venues (id, name, address, city) VALUES (?, 'Hội trường', ?,"
                        + " 'HCM')",
                venue,
                venue.toString());
        jdbc.update(
                """
INSERT INTO app.events (id, organizer_id, slug, title, category, description, status)
VALUES (?, ?, ?, 'Đêm nhạc', 'music', '', 'published')
""",
                event,
                organizer,
                event.toString());
        jdbc.update(
                """
INSERT INTO app.showtimes
  (id, event_id, venue_id, starts_at, ends_at, sale_starts_at, sale_ends_at, queue_enabled)
VALUES (?, ?, ?, now() + interval '1 day', now() + interval '25 hours',
        now() - interval '1 day', now() + interval '1 hour', false)
""",
                showtime,
                event,
                venue);
    }

    @Test
    void E10_dashboardShowsAllOrderStatesWithMaskedContactsAndScopedAccess() throws Exception {
        String secondEmail = "b-" + UUID.randomUUID() + "@example.test";
        String thirdEmail = "c-" + UUID.randomUUID() + "@example.test";
        UUID secondBuyer = registerBuyer(secondEmail);
        UUID thirdBuyer = registerBuyer(thirdEmail);
        jdbc.update(
                "UPDATE app.users SET name = 'Nguyễn Văn Anh' WHERE id IN (?, ?, ?)",
                buyer,
                secondBuyer,
                thirdBuyer);
        UUID owner = member(organizer, "owner", "organizer");
        UUID staff = member(organizer, "staff", "staff");
        UUID manager = member(organizer, "manager", "organizer");
        UUID otherOrganizer = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO app.organizers (id, name, status) VALUES (?, 'Other', 'approved')",
                otherOrganizer);
        UUID outsider = member(otherOrganizer, "owner", "organizer");
        String path = "/org/showtimes/" + showtime + "/stats";
        problem(send(outsider, "organizer", "GET", path, null, null), 404, "showtime_not_found");
        problem(send(buyer, "GET", path, null, null), 404, "showtime_not_found");

        String soldTier = ticket(100_000, 10);
        String heldTier = ticket(70_000, 10);
        String expired = placeOrder(heldTier, 1);
        awaitStatus(expired, "expired");
        String refund = placeOrder(soldTier, 1);
        awaitStatus(refund, "expired");
        String firstPaid = placeOrder(secondBuyer, soldTier, 9);
        payDashboardOrder(firstPaid, 900_000);
        awaitConfirmation(firstPaid);
        String secondPaid = placeOrder(thirdBuyer, soldTier, 1);
        payDashboardOrder(secondPaid, 100_000);
        awaitConfirmation(secondPaid);
        payDashboardOrder(refund, 100_000);
        awaitStatus(refund, "refund_required");
        // Ticket email delivery also calls Auth. Let it finish before isolating the stats request.
        await(
                () ->
                        assertThat(
                                        jdbc.queryForObject(
                                                "SELECT count(*) FROM app.sent_notifications WHERE"
                                                        + " order_id IN (?, ?)",
                                                Long.class,
                                                UUID.fromString(firstPaid),
                                                UUID.fromString(secondPaid)))
                                .isEqualTo(2));
        String pending = placeOrder(heldTier, 3);

        clearInvocations(inventory, dashboardOrders, auth);
        var response = send(staff, "staff", "GET", path, null, null);
        JsonNode stats = body(response, 200);
        verify(inventory, times(1)).listTicketTypes(any());
        verify(dashboardOrders, times(1)).read(any(), any());
        verify(auth, times(1)).buyerContacts(any());
        verify(auth).buyerContacts(Set.of(buyer, secondBuyer, thirdBuyer));
        verifyNoMoreInteractions(inventory, dashboardOrders, auth);
        assertThat(stats.path("showtime").path("saleStatus").asText()).isEqualTo("on_sale");
        assertThat(stats.path("showtime").path("ticketTypesLocked").asBoolean()).isTrue();
        assertThat(stats.path("kpis"))
                .isEqualTo(
                        json.readTree(
                                """
{"revenue":1000000,"ticketsSold":10,"ticketsHeld":3,"ticketsRemaining":7,"refundRequiredCount":1}
"""));
        for (JsonNode tier : stats.path("tiers")) {
            boolean soldOut = tier.path("ticketTypeId").asText().equals(soldTier);
            assertThat(tier.path("total").asInt()).isEqualTo(10);
            assertThat(tier.path("sold").asInt()).isEqualTo(soldOut ? 10 : 0);
            assertThat(tier.path("held").asInt()).isEqualTo(soldOut ? 0 : 3);
            assertThat(tier.path("remaining").asInt()).isEqualTo(soldOut ? 0 : 7);
            assertThat(tier.path("progressPct").asInt()).isEqualTo(soldOut ? 100 : 30);
        }
        var expected =
                Map.of(
                        firstPaid,
                        "paid",
                        secondPaid,
                        "paid",
                        expired,
                        "expired",
                        refund,
                        "refund_required",
                        pending,
                        "pending");
        assertThat(stats.path("recentBuyers")).hasSize(5);
        assertThat(stats.path("recentBuyers").get(0).path("orderId").asText()).isEqualTo(pending);
        var paidEmails = Map.of(firstPaid, secondEmail, secondPaid, thirdEmail);
        for (JsonNode row : stats.path("recentBuyers")) {
            String orderId = row.path("orderId").asText();
            assertThat(row.path("status").asText()).isEqualTo(expected.get(orderId));
            assertThat(row.path("buyerNameMasked").asText()).isEqualTo("N*** A.");
            String email = paidEmails.getOrDefault(orderId, email(buyer));
            assertThat(row.path("buyerEmailMasked").asText())
                    .isEqualTo(email.substring(0, 1) + "***" + email.substring(email.indexOf('@')));
        }
        assertThat(response.body())
                .doesNotContain("Nguyễn Văn Anh", email(buyer), secondEmail, thirdEmail, "phone");
        body(send(owner, "organizer", "GET", path, null, null), 200);
        body(send(manager, "organizer", "GET", path, null, null), 200);
    }

    @Test
    void dashboardPaginatesFromTheLastOrderWithStableTieBreaking() throws Exception {
        UUID owner = member(organizer, "owner", "organizer");
        String path = "/org/showtimes/" + showtime + "/stats";
        assertThat(body(send(owner, "GET", path, null, null), 200).path("recentBuyers")).isEmpty();
        String ticket = ticket(100_000, 10);
        List<String> ids = new ArrayList<>();
        for (int index = 0; index < 11; index++) {
            String order = placeOrder(ticket, 1);
            ids.add(order);
            var release = send(buyer, "DELETE", "/holds/" + orderHold(order), null, null);
            assertThat(release.statusCode()).isEqualTo(204);
            awaitStatus(order, "cancelled");
        }
        jdbc.update("UPDATE app.orders SET created_at = now() WHERE showtime_id = ?", showtime);
        var newestFirst = ids.stream().sorted(java.util.Comparator.reverseOrder()).toList();
        var first = body(send(owner, "GET", path, null, null), 200);
        assertThat(first.path("recentBuyers"))
                .extracting(row -> row.path("orderId").asText())
                .containsExactlyElementsOf(newestFirst.subList(0, 10));
        String cursor =
                java.net.URLEncoder.encode(
                        first.path("nextCursor").asText(), StandardCharsets.UTF_8);
        var next = body(send(owner, "GET", path + "?cursor=" + cursor, null, null), 200);
        assertThat(next.path("recentBuyers"))
                .extracting(row -> row.path("orderId").asText())
                .containsExactly(newestFirst.getLast());
        assertThat(next.path("nextCursor").isMissingNode() || next.path("nextCursor").isNull())
                .isTrue();
        problem(send(owner, "GET", path + "?cursor=invalid", null, null), 400, "invalid_cursor");
    }

    @Test
    void checkinShowtimesAreScopedToOrganizerMembership() throws Exception {
        UUID staff = member(organizer, "staff", "staff");
        UUID other = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO app.organizers (id, name, status) VALUES (?, 'Other', 'approved')",
                other);
        jdbc.update(
                """
INSERT INTO app.events (id, organizer_id, slug, title, category, description, status)
VALUES (?, ?, ?, 'Other event', 'music', '', 'published')
""",
                event,
                other,
                event.toString());
        jdbc.update(
                """
INSERT INTO app.showtimes
  (id, event_id, venue_id, starts_at, ends_at, sale_starts_at, sale_ends_at, queue_enabled)
SELECT ?, ?, venue_id, starts_at, ends_at, sale_starts_at, sale_ends_at, queue_enabled
FROM app.showtimes WHERE id = ?
""",
                UUID.randomUUID(),
                event,
                showtime);
        String path = "/checkin/showtimes";
        var listed = body(send(staff, "staff", "GET", path, null, null), 200);
        assertThat(listed).hasSize(1);
        assertThat(listed.at("/0/showtimeId").asText()).isEqualTo(showtime.toString());
        assertThat(listed.at("/0/eventTitle").asText()).isEqualTo("Đêm nhạc");
        assertThat(listed.at("/0/venueName").asText()).isEqualTo("Hội trường");
        assertThat(listed.at("/0/startsAt").isTextual()).isTrue();
        assertThat(body(send(buyer, "GET", path, null, null), 200)).isEmpty();
    }

    @Test
    void AC13_prometheusReflectsPurchaseAndCheckinWithoutPrivateLabels() throws Exception {
        String type = ticket(100_000, 10);
        UUID staff = member(organizer, "staff", "staff");
        Instant now = Instant.now();
        queue.configureShowtime(
                ConfigureShowtimeRequest.newBuilder()
                        .setShowtimeId(showtime.toString())
                        .setRequestId(key())
                        .setQueueEnabled(true)
                        .setSaleStartsAtEpochMillis(now.minusSeconds(5).toEpochMilli())
                        .setSaleEndsAtEpochMillis(now.plusSeconds(3600).toEpochMilli())
                        .build());
        var stale =
                queue.join(
                        JoinRequest.newBuilder()
                                .setShowtimeId(showtime.toString())
                                .setUserId(UUID.randomUUID().toString())
                                .setRequestId(key())
                                .build());
        queue.join(
                JoinRequest.newBuilder()
                        .setShowtimeId(showtime.toString())
                        .setUserId(buyer.toString())
                        .setRequestId(key())
                        .build());
        redis.opsForHash()
                .put(
                        "queue:{" + showtime + "}:entry:" + stale.getQueueId(),
                        "lastSeen",
                        Long.toString(now.minusSeconds(70).toEpochMilli()));
        String showtimeTag = "showtime=\"" + showtime + "\"";
        String typeTag = "ticket_type=\"" + type + "\"";
        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(20))
                .untilAsserted(
                        () -> {
                            String metrics = scrape();
                            assertThat(metrics)
                                    .contains(
                                            "lettuce_command_completion_seconds_bucket{",
                                            "lettuce_command_completion_seconds_max{",
                                            "ticketbox_task_duration_seconds_bucket{",
                                            "ticketbox_task_duration_seconds_max{",
                                            "task=\"queue_waiting_gauge\"",
                                            "process_cpu_usage",
                                            "system_cpu_usage");
                            assertThat(sample(metrics, MetricNames.QUEUE_WAITING, showtimeTag))
                                    .isEqualTo(2);
                            assertThat(
                                            sample(
                                                    metrics,
                                                    MetricNames.SHOWTIME_INFO,
                                                    showtimeTag,
                                                    "event_title=\"Đêm nhạc\""))
                                    .isEqualTo(1);
                        });
        admissions.admit();

        String before = scrape();
        String order = placeOrder(type, 10);
        var failed =
                send(
                        UUID.randomUUID(),
                        "POST",
                        "/holds",
                        key(),
                        """
                        {"showtimeId":"%s","items":[{"ticketTypeId":"%s","qty":1}]}
                        """
                                .formatted(showtime, type));
        problem(failed, 409, "sold_out");
        byte[] webhookBody = paymentBody(key(), order, 1_000_000L, "SUCCEEDED");
        long epoch = Instant.now().getEpochSecond();
        assertThat(webhook(webhookBody, epoch, false).statusCode()).isEqualTo(401);
        assertThat(webhook(webhookBody, epoch, true).statusCode()).isEqualTo(200);
        assertThat(webhook(webhookBody, epoch, true).statusCode()).isEqualTo(200);
        awaitConfirmation(order);
        await(
                () ->
                        assertThat(
                                        body(
                                                        send(
                                                                staff,
                                                                "staff",
                                                                "GET",
                                                                "/checkin/showtimes/"
                                                                        + showtime
                                                                        + "/manifest",
                                                                null,
                                                                null),
                                                        200)
                                                .path("tickets"))
                                .hasSize(10));
        String ticketId =
                jdbc.queryForObject(
                                "SELECT id FROM app.tickets WHERE order_id = ? LIMIT 1",
                                UUID.class,
                                UUID.fromString(order))
                        .toString();
        String qr =
                body(send(buyer, "GET", "/me/tickets/" + ticketId, null, null), 200)
                        .path("qrPayload")
                        .asText();
        var scan =
                Map.of(
                        "scanId",
                        UUID.randomUUID(),
                        "showtimeId",
                        showtime,
                        "qr",
                        qr,
                        "scannedAt",
                        Instant.now().toString());
        var batch = Map.of("deviceId", "test-device", "gate", "North", "scans", List.of(scan));
        assertThat(
                        body(
                                        send(
                                                staff,
                                                "staff",
                                                "POST",
                                                "/checkin/scans",
                                                key(),
                                                json.writeValueAsString(batch)),
                                        200)
                                .at("/results/0/outcome")
                                .asText())
                .isEqualTo("accepted");

        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(20))
                .untilAsserted(
                        () -> {
                            String output = scrape();
                            assertThat(sample(output, MetricNames.QUEUE_WAITING, showtimeTag))
                                    .isZero();
                            assertThat(sample(output, MetricNames.QUEUE_ADMITTED, showtimeTag))
                                    .isEqualTo(1);
                            assertThat(sample(output, MetricNames.QUEUE_DROPPED, showtimeTag))
                                    .isEqualTo(1);
                            assertThat(
                                            sample(
                                                    output,
                                                    MetricNames.INVENTORY_AVAILABLE,
                                                    showtimeTag,
                                                    typeTag))
                                    .isZero();
                            assertThat(
                                            sample(
                                                    output,
                                                    MetricNames.TICKET_TYPE_INFO,
                                                    showtimeTag,
                                                    typeTag,
                                                    "name=\"Standard\""))
                                    .isEqualTo(1);
                            assertIncrease(
                                    before, output, MetricNames.HOLDS, "outcome=\"created\"");
                            assertIncrease(
                                    before, output, MetricNames.HOLDS, "outcome=\"sold_out\"");
                            assertIncrease(
                                    before,
                                    output,
                                    MetricNames.HOLDS_RELEASED,
                                    "reason=\"confirmed\"");
                            assertIncrease(
                                    before, output, MetricNames.ORDERS, "status=\"pending\"");
                            assertIncrease(before, output, MetricNames.ORDERS, "status=\"paid\"");
                            assertIncrease(
                                    before, output, MetricNames.WEBHOOKS, "result=\"processed\"");
                            assertIncrease(
                                    before, output, MetricNames.WEBHOOKS, "result=\"duplicate\"");
                            assertIncrease(
                                    before,
                                    output,
                                    MetricNames.WEBHOOKS,
                                    "result=\"invalid_signature\"");
                            assertIncrease(
                                    before, output, MetricNames.SCANS, "outcome=\"accepted\"");
                            assertIncrease(
                                    before, output, MetricNames.PROBLEM, "code=\"sold_out\"");
                            assertPrivateLabels(output);
                        });
        var app =
                http.send(
                        HttpRequest.newBuilder(
                                        URI.create(
                                                "http://127.0.0.1:"
                                                        + port
                                                        + "/actuator/prometheus"))
                                .GET()
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
        assertThat(app.statusCode()).isNotEqualTo(200);
        assertThat(app.body()).doesNotContain(MetricNames.HOLDS);
    }

    private String scrape() throws Exception {
        var response =
                http.send(
                        HttpRequest.newBuilder(
                                        URI.create(
                                                "http://127.0.0.1:"
                                                        + managementPort
                                                        + "/actuator/prometheus"))
                                .GET()
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as("GET /actuator/prometheus").isEqualTo(200);
        return response.body();
    }

    private static double sample(String output, String metric, String... labels) {
        return output.lines()
                .filter(line -> line.startsWith(metric + "{"))
                .filter(line -> java.util.Arrays.stream(labels).allMatch(line::contains))
                .mapToDouble(
                        line ->
                                Double.parseDouble(
                                        line.substring(line.lastIndexOf('}') + 1).trim()))
                .findFirst()
                .orElse(Double.NaN);
    }

    private static void assertIncrease(String before, String after, String name, String label) {
        double old = sample(before, name, label);
        assertThat(sample(after, name, label)).isEqualTo(Double.isNaN(old) ? 1 : old + 1);
    }

    private static void assertPrivateLabels(String output) {
        var labels = Pattern.compile("([a-zA-Z_][a-zA-Z_0-9]*)=\"((?:\\\\.|[^\"\\\\])*)\"");
        var uuid = Pattern.compile("(?i)[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");
        var pii =
                Pattern.compile(
                        "[^\\s@]+@[^\\s@]+|(?:\\d{1,3}\\.){3}\\d{1,3}|::[0-9a-f]+|(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}");
        var forbidden =
                java.util.Set.of(
                        "userid",
                        "email",
                        "ip",
                        "orderid",
                        "holdid",
                        "queueid",
                        "scanid",
                        "ticketid",
                        "token");
        output.lines()
                .filter(line -> !line.startsWith("#"))
                .forEach(
                        line -> {
                            var match = labels.matcher(line);
                            while (match.find()) {
                                String name = match.group(1);
                                String value = match.group(2);
                                assertThat(forbidden)
                                        .doesNotContain(
                                                name.replace("_", "")
                                                        .toLowerCase(java.util.Locale.ROOT));
                                assertThat(pii.matcher(value).find())
                                        .as("PII in label %s", name)
                                        .isFalse();
                                if (!name.equals("showtime") && !name.equals("ticket_type")) {
                                    assertThat(uuid.matcher(value).find())
                                            .as("UUID in label %s", name)
                                            .isFalse();
                                }
                            }
                        });
    }

    @Test
    void purchasedTicketAppearsInScopedManifestAndChecksIn() throws Exception {
        UUID staff = member(organizer, "staff", "staff");
        UUID owner = member(organizer, "owner", "organizer");
        UUID manager = member(organizer, "manager", "organizer");
        UUID other = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO app.organizers (id, name, status) VALUES (?, 'Other', 'approved')",
                other);
        UUID outsider = member(other, "owner", "organizer");
        String path = "/checkin/showtimes/" + showtime + "/manifest";
        for (UUID user : List.of(owner, manager)) {
            assertThat(send(user, "organizer", "GET", path, null, null).statusCode())
                    .isEqualTo(200);
        }
        problem(send(outsider, "organizer", "GET", path, null, null), 404, "showtime_not_found");
        problem(send(buyer, "GET", path, null, null), 404, "showtime_not_found");

        String order = placeOrder(ticket(100_000, 5), 1);
        payDashboardOrder(order, 100_000);
        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(5))
                .untilAsserted(
                        () ->
                                assertThat(
                                                body(
                                                                send(
                                                                        staff, "staff", "GET", path,
                                                                        null, null),
                                                                200)
                                                        .path("tickets"))
                                        .hasSize(1));
        var response = send(staff, "staff", "GET", path, null, null);
        var manifest = body(response, 200);
        var ticket = manifest.at("/tickets/0");
        assertThat(ticket.path("qrVersion").asInt()).isEqualTo(1);
        assertThat(response.body()).doesNotContain(email(buyer), "\"email\"", "\"name\"");
        assertThat(manifest.at("/qrKey/alg").asText()).isEqualTo("EdDSA");
        assertThat(Base64.getUrlDecoder().decode(manifest.at("/qrKey/publicKey").asText()))
                .hasSize(32);
        String etag = response.headers().firstValue("ETag").orElseThrow();
        var conditional =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
                        .header("Authorization", "Bearer " + tokens.issue(staff, "staff"))
                        .header("If-None-Match", etag)
                        .GET()
                        .build();
        assertThat(http.send(conditional, HttpResponse.BodyHandlers.ofString()).statusCode())
                .isEqualTo(304);
        UUID manifestTicket = UUID.fromString(ticket.path("ticketId").asText());
        jdbc.update(
                "UPDATE checkin.tickets SET qr_version = 2 WHERE ticket_id = ?", manifestTicket);
        var versionChanged = http.send(conditional, HttpResponse.BodyHandlers.ofString());
        assertThat(body(versionChanged, 200).at("/tickets/0/qrVersion").asInt()).isEqualTo(2);
        assertThat(versionChanged.headers().firstValue("ETag").orElseThrow()).isNotEqualTo(etag);
        jdbc.update(
                "UPDATE checkin.tickets SET qr_version = 1 WHERE ticket_id = ?", manifestTicket);

        var qr =
                body(
                                send(
                                        buyer,
                                        "GET",
                                        "/me/tickets/" + ticket.path("ticketId").asText(),
                                        null,
                                        null),
                                200)
                        .path("qrPayload")
                        .asText();
        var scan =
                Map.of(
                        "scanId",
                        UUID.randomUUID(),
                        "showtimeId",
                        showtime,
                        "qr",
                        qr,
                        "scannedAt",
                        Instant.now().toString());
        var batch = Map.of("deviceId", "test-device", "gate", "North", "scans", List.of(scan));
        var scans = "/checkin/scans";
        problem(
                send(outsider, "organizer", "POST", scans, key(), json.writeValueAsString(batch)),
                404,
                "showtime_not_found");
        var oversized =
                Map.of(
                        "deviceId",
                        "test-device",
                        "gate",
                        "North",
                        "scans",
                        java.util.Collections.nCopies(501, scan));
        problem(
                send(staff, "staff", "POST", scans, key(), json.writeValueAsString(oversized)),
                400,
                "http_400");
        var result =
                body(
                        send(staff, "staff", "POST", scans, key(), json.writeValueAsString(batch)),
                        200);
        assertThat(result.at("/results/0/outcome").asText()).isEqualTo("accepted");
        assertThat(result.at("/results/0/ticketId").asText())
                .isEqualTo(ticket.path("ticketId").asText());
        var updated = http.send(conditional, HttpResponse.BodyHandlers.ofString());
        assertThat(body(updated, 200).at("/tickets/0/usedGate").asText()).isEqualTo("North");
        assertThat(updated.headers().firstValue("ETag").orElseThrow()).isNotEqualTo(etag);
    }

    private UUID member(UUID organization, String membership, String role) {
        UUID user = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO app.users (id, email, role) VALUES (?, ?, ?)",
                user,
                email(user),
                role);
        jdbc.update(
                "INSERT INTO app.organizer_members (organizer_id, user_id, role) VALUES (?, ?, ?)",
                organization,
                user,
                membership);
        return user;
    }

    private UUID registerBuyer(String email) throws Exception {
        assertThat(
                        send(
                                        null,
                                        "POST",
                                        "/auth/otp/request",
                                        key(),
                                        json.writeValueAsString(Map.of("email", email)))
                                .statusCode())
                .isEqualTo(202);
        var inboxPath = "/api/v1/search?query=to%3A" + email;
        await(() -> assertThat(json.readTree(mailpit(inboxPath)).path("messages")).hasSize(1));
        var messageId =
                json.readTree(mailpit(inboxPath)).path("messages").get(0).path("ID").asText();
        var message = json.readTree(mailpit("/api/v1/message/" + messageId));
        var code = Pattern.compile("\\b[0-9]{6}\\b").matcher(message.path("Text").asText());
        assertThat(code.find()).isTrue();
        var session =
                body(
                        send(
                                null,
                                "POST",
                                "/auth/otp/verify",
                                key(),
                                json.writeValueAsString(
                                        Map.of("email", email, "code", code.group()))),
                        200);
        assertThat(session.at("/user/role").asText()).isEqualTo("buyer");
        return UUID.fromString(session.at("/user/id").asText());
    }

    private String placeOrder(String tier, int quantity) throws Exception {
        return placeOrder(buyer, tier, quantity);
    }

    private String placeOrder(UUID user, String tier, int quantity) throws Exception {
        String id = hold(user, tier, quantity).path("holdId").asText();
        return body(create(user, id, key()), 201).path("orderId").asText();
    }

    private void payDashboardOrder(String order, long amount) throws Exception {
        assertThat(
                        webhook(
                                        paymentBody(key(), order, amount, "SUCCEEDED"),
                                        Instant.now().getEpochSecond(),
                                        true)
                                .statusCode())
                .isEqualTo(200);
    }

    @Test
    void AC12_pausedRedisRejectsHoldQuicklyAndRecoversWithoutOversell() throws Exception {
        String type = ticket(100_000, 1, 1);
        String requestKey = key();
        String payload =
                """
                {"showtimeId":"%s","items":[{"ticketTypeId":"%s","qty":1}]}
                """
                        .formatted(showtime, type);

        var docker = REDIS.getDockerClient();
        docker.pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            long started = System.nanoTime();
            var response = send(buyer, "POST", "/holds", requestKey, payload);
            assertThat(Duration.ofNanos(System.nanoTime() - started))
                    .isLessThan(Duration.ofSeconds(2));
            problem(response, 503, "service_unavailable");
            assertThat(response.headers().firstValue("Content-Type").orElseThrow())
                    .startsWith("application/problem+json");
            assertThat(response.headers().firstValue("Retry-After")).contains("5");
            assertThat(body(response, 503).path("retryAfterSeconds").asInt()).isEqualTo(5);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT count(*) FROM inventory.holds WHERE showtime_id = ?",
                                    Long.class,
                                    showtime))
                    .isZero();
        } finally {
            docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
        }

        assertThat(
                        body(send(buyer, "POST", "/holds", requestKey, payload), 201)
                                .path("holdId")
                                .asText())
                .isNotBlank();
        problem(send(UUID.randomUUID(), "POST", "/holds", key(), payload), 409, "sold_out");
        assertThat(
                        jdbc.queryForObject(
                                """
                                SELECT count(*) FROM inventory.ticket_types
                                WHERE showtime_id = ? AND sold_qty + held_qty > total_qty
                                """,
                                Long.class,
                                showtime))
                .isZero();
    }

    @Test
    void holdDetailsArePrivateAndActiveConflictReturnsOwnedHoldId() throws Exception {
        String type = ticket(100_000, 10);
        String id = hold(buyer, type, 2).path("holdId").asText();
        var ownResponse = send(buyer, "GET", "/holds/" + id, null, null);
        assertThat(ownResponse.headers().firstValue("Date")).isPresent();
        var own = body(ownResponse, 200);
        assertThat(own.path("showtimeId").asText()).isEqualTo(showtime.toString());
        assertThat(own.path("status").asText()).isEqualTo("active");
        assertThat(own.path("items").get(0).path("qty").asInt()).isEqualTo(2);
        assertThat(own.path("items").get(0).path("unitPrice").asLong()).isEqualTo(100_000);
        assertThat(
                        body(send(UUID.randomUUID(), "GET", "/holds/" + id, null, null), 404)
                                .path("code")
                                .asText())
                .isEqualTo("hold_not_found");
        var conflict =
                body(
                        send(
                                buyer,
                                "POST",
                                "/holds",
                                key(),
                                """
                                {"showtimeId":"%s","items":[{"ticketTypeId":"%s","qty":1}]}
                                """
                                        .formatted(showtime, type)),
                        409);
        assertThat(conflict.path("code").asText()).isEqualTo("hold_active_exists");
        assertThat(conflict.path("holdId").asText()).isEqualTo(id);
    }

    @Test
    void ticketEmailRetriesOutsideJdbcTransactionAndDeduplicatesReplays() throws Exception {
        var failOnce = new AtomicBoolean(true);
        doAnswer(
                        invocation -> {
                            assertThat(TransactionSynchronizationManager.isSynchronizationActive())
                                    .isFalse();
                            if (failOnce.getAndSet(false)) {
                                throw new MailSendException("Simulated SMTP outage");
                            }
                            return invocation.callRealMethod();
                        })
                .when(mailSender)
                .send(any(MimeMessage.class));

        UUID order = UUID.fromString(placeOrder(ticket(100_000, 10), 1));
        deliver(order.toString(), "SUCCEEDED");
        await(() -> assertThat(failOnce).isFalse());
        String sentCount = "SELECT count(*) FROM app.sent_notifications WHERE order_id = ?";
        assertThat(jdbc.queryForObject(sentCount, Integer.class, order)).isZero();

        await(
                () -> {
                    publications.resubmitIncompletePublications(
                            publication ->
                                    publication.getEvent() instanceof TicketsIssued issued
                                            && issued.orderId().equals(order));
                    assertThat(jdbc.queryForObject(sentCount, Integer.class, order)).isOne();
                });

        var ticketIds =
                jdbc.queryForList(
                        "SELECT id FROM app.tickets WHERE order_id = ?", UUID.class, order);
        var replay = new TicketsIssued(order, buyer, ticketIds);
        transaction.executeWithoutResult(tx -> events.publishEvent(replay));
        transaction.executeWithoutResult(tx -> events.publishEvent(replay));
        await(
                () ->
                        assertThat(
                                        jdbc.queryForObject(
                                                """
                                                SELECT count(*) FROM app.event_publication
                                                WHERE listener_id LIKE '%TicketEmailListener.send%'
                                                  AND serialized_event LIKE ?
                                                  AND completion_date IS NOT NULL
                                                """,
                                                Integer.class, "%" + order + "%"))
                                .isEqualTo(3));
        assertThat(
                        json.readTree(mailpit("/api/v1/search?query=to%3A" + email(buyer)))
                                .path("messages"))
                .hasSize(1);
    }

    @Test
    void AC1_E3_E9_mockCheckoutIssuesVerifiableTicketsAndOneInlineEmailOnReplay(@TempDir Path temp)
            throws Exception {
        String type = ticket(100_000, 10);
        UUID order = buyThroughMockCheckout(type, temp);
        await(() -> assertThat(ticketCount(order)).isEqualTo(2));

        UUID item =
                jdbc.queryForObject(
                        "SELECT id FROM app.order_items WHERE order_id = ?", UUID.class, order);
        for (int attempt = 0; attempt < 3; attempt++) {
            transaction.executeWithoutResult(
                    tx ->
                            events.publishEvent(
                                    new OrderConfirmed(
                                            order,
                                            buyer,
                                            showtime,
                                            List.of(
                                                    new ConfirmedItem(
                                                            item,
                                                            UUID.fromString(type),
                                                            "Standard",
                                                            2)))));
        }
        await(
                () ->
                        assertThat(
                                        jdbc.queryForObject(
                                                """
SELECT count(*) FROM app.event_publication WHERE event_type LIKE '%$OrderConfirmed'
  AND serialized_event LIKE ? AND completion_date IS NOT NULL
""",
                                                Long.class, "%" + order + "%"))
                                .isEqualTo(4));
        assertThat(ticketCount(order)).isEqualTo(2);

        var upcoming = body(send(buyer, "GET", "/me/tickets?tab=upcoming", null, null), 200);
        assertThat(upcoming).hasSize(2);
        assertThat(upcoming.get(0).path("code").asText())
                .isNotEqualTo(upcoming.get(1).path("code").asText());
        for (JsonNode ticket : upcoming) {
            assertThat(ticket.path("eventName").asText()).isEqualTo("Đêm nhạc");
            String id = ticket.path("id").asText();
            String qr = ticket.path("qrPayload").asText();
            assertThat(body(send(buyer, "GET", "/me/tickets/" + id, null, null), 200))
                    .isEqualTo(ticket);
            problem(
                    send(UUID.randomUUID(), "GET", "/me/tickets/" + id, null, null),
                    404,
                    "ticket_not_found");
            var parts = qr.split("\\.");
            var decode = Base64.getUrlDecoder();
            var publicKey = AuthTestKeys.qrPublicKey();
            var header = json.readTree(decode.decode(parts[0]));
            assertThat(header.path("alg").asText()).isEqualTo("EdDSA");
            assertThat(header.path("kid").asText())
                    .isEqualTo(
                            Base64.getUrlEncoder()
                                    .withoutPadding()
                                    .encodeToString(
                                            MessageDigest.getInstance("SHA-256")
                                                    .digest(publicKey.getEncoded())));
            var claims = json.readTree(decode.decode(parts[1]));
            Set<String> fields = new HashSet<>();
            claims.fieldNames().forEachRemaining(fields::add);
            assertThat(fields).containsExactlyInAnyOrder("tid", "sid", "v", "iat");
            assertThat(claims.path("tid").asText()).isEqualTo(id);
            assertThat(claims.path("sid").asText()).isEqualTo(showtime.toString());
            assertThat(claims.path("v").asInt()).isEqualTo(1);
            var verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(publicKey);
            verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            assertThat(verifier.verify(decode.decode(parts[2]))).isTrue();
            char replacement = parts[1].charAt(0) == 'A' ? 'B' : 'A';
            verifier.update(
                    (parts[0] + "." + replacement + parts[1].substring(1))
                            .getBytes(StandardCharsets.US_ASCII));
            assertThat(verifier.verify(decode.decode(parts[2]))).isFalse();
        }
        assertThat(body(send(buyer, "GET", "/me/tickets?tab=past", null, null), 200)).isEmpty();
        jdbc.update(
                """
                UPDATE app.showtimes SET starts_at = now() - interval '2 hours',
                ends_at = now() - interval '1 hour', sale_ends_at = now() - interval '3 hours'
                WHERE id = ?
                """,
                showtime);
        assertThat(body(send(buyer, "GET", "/me/tickets?tab=past", null, null), 200)).hasSize(2);
        assertThat(body(send(buyer, "GET", "/me/tickets?tab=upcoming", null, null), 200)).isEmpty();

        await(
                () ->
                        assertThat(
                                        jdbc.queryForObject(
                                                "SELECT count(*) FROM app.sent_notifications WHERE"
                                                        + " order_id = ?",
                                                Long.class,
                                                order))
                                .isOne());
        var inbox =
                json.readTree(mailpit("/api/v1/search?query=to%3A" + email(buyer)))
                        .path("messages");
        assertThat(inbox).hasSize(1);
        var message =
                new MimeMessage(
                        (Session) null,
                        new ByteArrayInputStream(
                                mailpit(
                                        "/api/v1/message/"
                                                + inbox.get(0).path("ID").asText()
                                                + "/raw")));
        assertThat(message.getMessageID()).isEqualTo("<tickets-" + order + "@vehub.local>");
        assertThat(inlineQrParts(message, upcoming)).isEqualTo(2);
    }

    private UUID buyThroughMockCheckout(String type, Path temp) throws Exception {
        var log = temp.resolve("mock-payment.log");
        var mock =
                new ProcessBuilder(
                                ProcessHandle.current().info().command().orElseThrow(),
                                "-jar",
                                System.getProperty("ticketbox.mock-payment.jar"),
                                "--server.port=0",
                                "--MOCK_PAYMENT_SECRET=test-payment-secret",
                                "--MOCK_PAYMENT_WEBHOOK_URL=http://127.0.0.1:"
                                        + port
                                        + "/api/v1/payments/mock/webhook")
                        .redirectErrorStream(true)
                        .redirectOutput(log.toFile())
                        .start();
        try {
            var portPattern = Pattern.compile("Tomcat started on port ([0-9]+)");
            await(() -> assertThat(portPattern.matcher(Files.readString(log)).find()).isTrue());
            var serverPort = portPattern.matcher(Files.readString(log));
            assertThat(serverPort.find()).isTrue();
            String holdId = hold(buyer, type, 2).path("holdId").asText();
            var created = body(create(buyer, holdId, key()), 201);
            UUID order = UUID.fromString(created.path("orderId").asText());
            var signed = URI.create(created.path("paymentUrl").asText());
            var url =
                    URI.create(
                            "http://127.0.0.1:"
                                    + serverPort.group(1)
                                    + signed.getRawPath()
                                    + "?"
                                    + signed.getRawQuery());
            var page =
                    http.send(
                            HttpRequest.newBuilder(url)
                                    .timeout(Duration.ofSeconds(5))
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            assertThat(page.statusCode()).isEqualTo(200);
            assertThat(page.body()).contains("Cổng thanh toán thử nghiệm", "Thanh toán thành công");
            var payment =
                    http.send(
                            HttpRequest.newBuilder(url)
                                    .timeout(Duration.ofSeconds(15))
                                    .header("Content-Type", "application/x-www-form-urlencoded")
                                    .POST(HttpRequest.BodyPublishers.ofString("action=success"))
                                    .build(),
                            HttpResponse.BodyHandlers.discarding());
            assertThat(payment.statusCode()).isEqualTo(303);
            assertThat(payment.headers().firstValue("Location"))
                    .contains("http://127.0.0.1:3000/orders/" + order + "/result");
            return order;
        } finally {
            mock.destroy();
            if (!mock.waitFor(5, TimeUnit.SECONDS)) {
                mock.destroyForcibly();
            }
        }
    }

    @Test
    void AC8_parallelOrdersIssueExactlyTheSoldQuantityForEveryTicketType() throws Exception {
        List<String> types = List.of(ticket(100_000, 10), ticket(100_000, 10));
        var paid = new ArrayList<Future<String>>();
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            for (String type : types) {
                for (int i = 0; i < 4; i++) {
                    UUID customer = UUID.randomUUID();
                    jdbc.update(
                            "INSERT INTO app.users (id, email, role) VALUES (?, ?, 'buyer')",
                            customer,
                            email(customer));
                    paid.add(
                            workers.submit(
                                    () -> {
                                        String holdId =
                                                hold(customer, type, 1).path("holdId").asText();
                                        String order =
                                                body(create(customer, holdId, key()), 201)
                                                        .path("orderId")
                                                        .asText();
                                        deliver(order, "SUCCEEDED");
                                        return order;
                                    }));
                }
            }
            for (var payment : paid) {
                awaitConfirmation(payment.get(20, TimeUnit.SECONDS));
            }
        }
        for (String type : types) {
            await(
                    () ->
                            assertThat(
                                            jdbc.queryForObject(
                                                    "SELECT count(*) FROM app.tickets WHERE"
                                                            + " ticket_type_id = ?",
                                                    Integer.class,
                                                    UUID.fromString(type)))
                                    .isEqualTo(4));
            assertThat(sold(type)).isEqualTo(4);
        }
    }

    private int ticketCount(UUID order) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM app.tickets WHERE order_id = ?", Integer.class, order);
    }

    private byte[] mailpit(String path) throws Exception {
        var request =
                HttpRequest.newBuilder(
                                URI.create(
                                        "http://"
                                                + MAILPIT.getHost()
                                                + ":"
                                                + MAILPIT.getMappedPort(8025)
                                                + path))
                        .timeout(Duration.ofSeconds(5))
                        .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(response.statusCode()).isEqualTo(200);
        return response.body();
    }

    private static int inlineQrParts(Part part, JsonNode tickets) throws Exception {
        if (part.isMimeType("multipart/*")) {
            var multipart = (Multipart) part.getContent();
            int count = 0;
            for (int index = 0; index < multipart.getCount(); index++) {
                count += inlineQrParts(multipart.getBodyPart(index), tickets);
            }
            return count;
        }
        if (part.isMimeType("image/png")) {
            assertThat(part.getDisposition()).isEqualTo(Part.INLINE);
            assertThat(ImageIO.read(part.getInputStream()).getWidth()).isEqualTo(256);
            return 1;
        }
        if (part.isMimeType("text/html")) {
            String html = HtmlUtils.htmlUnescape((String) part.getContent());
            assertThat(html).contains("Đêm nhạc", "/me/tickets", "Standard");
            for (JsonNode ticket : tickets) {
                assertThat(html)
                        .contains(ticket.path("code").asText())
                        .doesNotContain(ticket.path("qrPayload").asText());
            }
        }
        return 0;
    }

    private static String email(UUID user) {
        return user + "@example.test";
    }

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
                .startsWith("https://payments.example.test/pay/" + orderId + "?amount=700000&");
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
            assertThat(first.path("paymentUrl").asText())
                    .contains("/pay/" + orderId + "?amount=0&");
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

    @Test
    void rejectsBadSignatureAndTimestampAndPersistsAmountMismatch() throws Exception {
        String holdId = hold(buyer, ticket(100_000, 10), 1).path("holdId").asText();
        String orderId = body(create(buyer, holdId, key()), 201).path("orderId").asText();
        String txn = key();
        byte[] matching = paymentBody(txn, orderId, 100_000, "SUCCEEDED");
        long now = Instant.now().getEpochSecond();
        problem(webhook(matching, now, false), 401, "signature_invalid");
        problem(webhook(matching, now - 301, true), 401, "signature_invalid");
        assertThat(paymentCount(txn)).isZero();
        String updated = updatedAt(orderId);
        byte[] mismatch = paymentBody(txn, orderId, 100_001, "SUCCEEDED");
        problem(webhook(mismatch, now, true), 400, "payment_amount_mismatch");
        assertThat(webhook(mismatch, now, true).statusCode()).isEqualTo(200);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM app.payments WHERE provider_txn_id = ?",
                                String.class,
                                txn))
                .isEqualTo("mismatch");
        assertThat(updatedAt(orderId)).isEqualTo(updated);
    }

    @Test
    void E3_duplicateWebhookConfirmsOnceSequentiallyAndConcurrently() throws Exception {
        String ticket = ticket(100_000, 10);
        String holdId = hold(buyer, ticket, 2).path("holdId").asText();
        String orderId = body(create(buyer, holdId, key()), 201).path("orderId").asText();
        String txn = key();
        byte[] payload = paymentBody(txn, orderId, 200_000, "SUCCEEDED");
        long now = Instant.now().getEpochSecond();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var deliveries = new ArrayList<Future<Integer>>();
            for (int i = 0; i < 10; i++) {
                deliveries.add(
                        executor.submit(
                                () -> {
                                    start.await();
                                    return webhook(payload, now, true).statusCode();
                                }));
            }
            start.countDown();
            for (var delivery : deliveries) {
                assertThat(delivery.get(15, TimeUnit.SECONDS)).isEqualTo(200);
            }
        }
        awaitConfirmation(orderId);
        String updated = updatedAt(orderId);
        for (int i = 0; i < 3; i++) {
            assertThat(webhook(payload, now, true).statusCode()).isEqualTo(200);
        }
        assertThat(updatedAt(orderId)).isEqualTo(updated);
        assertThat(paymentCount(txn)).isOne();
        assertThat(publications(orderId, "OrderPaid")).isOne();
        assertThat(publications(orderId, "OrderConfirmed")).isOne();
        assertThat(publications(orderId, "PaymentSucceeded")).isOne();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM inventory.holds WHERE confirm_request_id = ?",
                                Long.class,
                                orderId))
                .isOne();
        assertThat(sold(ticket)).isEqualTo(2);
        assertThat(orderHold(orderId)).isEqualTo(UUID.fromString(holdId));
    }

    @Test
    void E3_failedAndSuccessfulAttemptsCanArriveInEitherOrder() throws Exception {
        for (boolean successFirst : new boolean[] {false, true}) {
            String holdId = hold(buyer, ticket(100_000, 10), 1).path("holdId").asText();
            String orderId = body(create(buyer, holdId, key()), 201).path("orderId").asText();
            if (successFirst) {
                deliver(orderId, "SUCCEEDED");
                awaitConfirmation(orderId);
            }
            deliver(orderId, "FAILED");
            await(
                    () ->
                            assertThat(
                                            jdbc.queryForObject(
                                                    "SELECT count(*) FROM app.order_failed_payments"
                                                            + " WHERE order_id = ?",
                                                    Long.class,
                                                    UUID.fromString(orderId)))
                                    .isOne());
            if (!successFirst) {
                awaitStatus(orderId, "pending");
                deliver(orderId, "SUCCEEDED");
            }
            awaitConfirmation(orderId);
            awaitStatus(orderId, "paid");
            assertThat(publications(orderId, "OrderPaid")).isOne();
        }
    }

    @Test
    void E4a_latePaymentReholdsAfterTtlEvenWithAnActiveHoldAndSalesClosed() throws Exception {
        String ticket = ticket(100_000, 10);
        String holdId = hold(buyer, ticket, 1).path("holdId").asText();
        String key = key();
        String orderId = body(create(buyer, holdId, key), 201).path("orderId").asText();
        awaitStatus(orderId, "expired");
        String another = hold(buyer, ticket, 1).path("holdId").asText();
        jdbc.update(
                "UPDATE inventory.ticket_types SET sale_starts_at = now() - interval '2 minutes',"
                        + " sale_ends_at = now() - interval '1 minute' WHERE id = ?",
                UUID.fromString(ticket));
        jdbc.update("DELETE FROM inventory.bookable_showtimes WHERE showtime_id = ?", showtime);
        deliver(orderId, "SUCCEEDED");
        awaitConfirmation(orderId);
        assertThat(orderHold(orderId)).isNotEqualTo(UUID.fromString(holdId));
        assertThat(holdStatus(orderHold(orderId))).isEqualTo("confirmed");
        assertThat(holdStatus(UUID.fromString(another))).isEqualTo("active");
        assertThat(sold(ticket)).isOne();
        assertThat(body(create(buyer, holdId, key), 201).path("orderId").asText())
                .isEqualTo(orderId);
    }

    @Test
    void E4b_latePaymentRequestsRefundWhenSomeoneElseBuysAllStock() throws Exception {
        String ticket = ticket(100_000, 10);
        String original = hold(buyer, ticket, 1).path("holdId").asText();
        String orderId = body(create(buyer, original, key()), 201).path("orderId").asText();
        awaitStatus(orderId, "expired");
        String other = hold(UUID.randomUUID(), ticket, 10).path("holdId").asText();
        inventory.confirm(ConfirmRequest.newBuilder().setHoldId(other).setRequestId(key()).build());
        deliver(orderId, "SUCCEEDED");
        awaitStatus(orderId, "refund_required");
        assertThat(sold(ticket)).isEqualTo(10);
        assertThat(publications(orderId, "OrderConfirmed")).isZero();
        assertThat(ticketCount(UUID.fromString(orderId))).isZero();
        assertStockInvariant();
    }

    @Test
    void expirySweepSharesJdbcPoolWithFiftyConcurrentRequests() throws Exception {
        assertThat(jobServer.getServerStatus().getWorkerPoolSize()).isEqualTo(4);
        assertThat(dataSource.getMaximumPoolSize()).isEqualTo(20);
        assertThat(dataSource.getConnectionTimeout()).isEqualTo(5000);

        String ticket = ticket(100_000, 10);
        String hold = hold(buyer, ticket, 1).path("holdId").asText();
        String order = body(create(buyer, hold, key()), 201).path("orderId").asText();
        UUID holdId = UUID.fromString(hold);
        await(() -> assertThat(jobStorage.deletePermanently(holdId)).isEqualTo(1));
        jdbc.update(
                "UPDATE inventory.holds SET expires_at = now() + interval '2 seconds' WHERE id = ?",
                holdId);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            transaction.executeWithoutResult(
                    ignored -> {
                        jdbc.queryForObject(
                                "SELECT id FROM inventory.holds WHERE id = ? FOR UPDATE",
                                UUID.class,
                                holdId);
                        // Keep the sweep inside its release transaction while HTTP reads run.
                        org.awaitility.Awaitility.await()
                                .atMost(Duration.ofSeconds(15))
                                .pollInSameThread()
                                .until(
                                        () ->
                                                jdbc.queryForObject(
                                                        """
SELECT EXISTS (
  SELECT 1 FROM pg_stat_activity
  WHERE pg_backend_pid() = ANY(pg_blocking_pids(pid))
)
""",
                                                        Boolean.class));
                        var ready = new CountDownLatch(50);
                        var start = new CountDownLatch(1);
                        List<Future<HttpResponse<String>>> requests = new ArrayList<>();
                        for (int i = 0; i < 50; i++) {
                            requests.add(
                                    executor.submit(
                                            () -> {
                                                ready.countDown();
                                                start.await();
                                                return get(buyer, order);
                                            }));
                        }
                        try {
                            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                            start.countDown();
                            for (var request : requests) {
                                assertThat(
                                                body(request.get(15, TimeUnit.SECONDS), 200)
                                                        .path("status")
                                                        .asText())
                                        .isEqualTo("pending");
                            }
                        } catch (Exception failure) {
                            throw new AssertionError("Concurrent order reads failed", failure);
                        } finally {
                            start.countDown();
                        }
                    });
        }

        awaitStatus(order, "expired");
        assertThat(available(ticket)).isEqualTo(10);
    }

    @Test
    void E4_webhookRacesExpiryJobFiftyTimesWithoutOversell() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 50; i++) {
                String ticket = ticket(100_000, 10);
                String original = hold(buyer, ticket, 1).path("holdId").asText();
                String orderId = body(create(buyer, original, key()), 201).path("orderId").asText();
                jdbc.update(
                        "UPDATE inventory.holds SET expires_at = now() - interval '1 millisecond'"
                                + " WHERE id = ?",
                        UUID.fromString(original));
                var start = new CountDownLatch(1);
                var expiry =
                        executor.submit(
                                () -> {
                                    start.await();
                                    expiryJobs.releaseExpiredHold(UUID.fromString(original));
                                    return null;
                                });
                var webhook =
                        executor.submit(
                                () -> {
                                    start.await();
                                    deliver(orderId, "SUCCEEDED");
                                    return null;
                                });
                start.countDown();
                expiry.get(15, TimeUnit.SECONDS);
                webhook.get(15, TimeUnit.SECONDS);
                awaitConfirmation(orderId);
                awaitStatus(orderId, "paid");
                assertThat(holdStatus(orderHold(orderId))).isEqualTo("confirmed");
                assertThat(sold(ticket)).isOne();
                assertStockInvariant();
            }
        }
    }

    private byte[] paymentBody(String txn, String order, long amount, String status)
            throws Exception {
        return json.writeValueAsBytes(
                Map.of(
                        "txnId",
                        txn,
                        "orderId",
                        order,
                        "amount",
                        amount,
                        "status",
                        status,
                        "occurredAt",
                        Instant.now().toString()));
    }

    private void deliver(String order, String status) throws Exception {
        assertThat(
                        webhook(
                                        paymentBody(key(), order, 100_000, status),
                                        Instant.now().getEpochSecond(),
                                        true)
                                .statusCode())
                .isEqualTo(200);
    }

    private HttpResponse<String> webhook(byte[] payload, long seconds, boolean authentic)
            throws Exception {
        String timestamp = Long.toString(seconds);
        String sig =
                new MockPaymentSignature("test-payment-secret")
                        .sign(timestamp + ".", authentic ? payload : new byte[0]);
        return http.send(
                HttpRequest.newBuilder(
                                URI.create(
                                        "http://localhost:"
                                                + port
                                                + "/api/v1/payments/mock/webhook"))
                        .timeout(Duration.ofSeconds(15))
                        .header("Content-Type", "application/json")
                        .header("X-Timestamp", timestamp)
                        .header("X-Signature", sig)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(payload))
                        .build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private long paymentCount(String txn) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM app.payments WHERE provider_txn_id = ?", Long.class, txn);
    }

    private long publications(String orderId, String eventType) {
        return jdbc.queryForObject(
                """
                SELECT count(*) FROM app.event_publication
                WHERE event_type LIKE ? AND serialized_event LIKE ?
                """,
                Long.class,
                "%$" + eventType,
                "%" + orderId + "%");
    }

    private void awaitConfirmation(String orderId) throws Exception {
        await(() -> assertThat(publications(orderId, "OrderConfirmed")).isOne());
    }

    private UUID orderHold(String orderId) {
        return jdbc.queryForObject(
                "SELECT hold_id FROM app.orders WHERE id = ?",
                UUID.class,
                UUID.fromString(orderId));
    }

    private String holdStatus(UUID holdId) {
        return jdbc.queryForObject(
                "SELECT status FROM inventory.holds WHERE id = ?", String.class, holdId);
    }

    private int sold(String ticket) {
        return jdbc.queryForObject(
                "SELECT sold_qty FROM inventory.ticket_types WHERE id = ?",
                Integer.class,
                UUID.fromString(ticket));
    }

    private void assertStockInvariant() {
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM inventory.ticket_types WHERE sold_qty +"
                                        + " held_qty > total_qty",
                                Long.class))
                .isZero();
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
        return ticket(price, max, 10);
    }

    private String ticket(long price, int max, int total) {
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
                                                .setTotalQty(total)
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
        return send(user, "buyer", verb, path, key, body);
    }

    private HttpResponse<String> send(
            UUID user, String role, String verb, String path, String key, String body)
            throws Exception {
        var request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
                        .timeout(Duration.ofSeconds(15));
        if (user != null) {
            request.header("Authorization", "Bearer " + tokens.issue(user, role));
        }
        if (path.equals("/auth/otp/request")) request.header("X-Turnstile-Token", "dev-pass");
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
