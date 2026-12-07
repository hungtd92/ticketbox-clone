package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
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
import vn.ticketbox.catalog.EventReviewed;
import vn.ticketbox.catalog.EventService;
import vn.ticketbox.platform.security.JwtIssuer;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminReviewIT {
    private static final String ADMIN = "/admin";
    private static final String AUDIT = ADMIN + "/audit-logs";
    private static final String EVENTS = ADMIN + "/events";
    private static final String ORGANIZERS = ADMIN + "/organizers";
    private static final String ORG_EVENTS = "/org/events";
    private static final String ORG_PROFILE = "/org/organizers";
    private static final Map<String, String> DRAFT =
            Map.of("title", "Buổi hòa nhạc", "category", "Nhạc sống", "description", "Acoustic");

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

    @LocalServerPort private int port;
    @Autowired private JwtIssuer jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private ApplicationEventPublisher publisher;
    @Autowired private TransactionTemplate transaction;
    @Autowired private EventService catalog;
    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void everyAdminRouteRequiresAdminRole() throws Exception {
        String id = UUID.randomUUID().toString();
        for (String role : List.of("buyer", "organizer", "staff")) {
            String token = jwt.issue(UUID.randomUUID(), role);
            for (String path : List.of(EVENTS, EVENTS + "/" + id, ORGANIZERS, AUDIT)) {
                assertThat(call(token, "GET", path, null).statusCode()).as(path).isEqualTo(403);
            }
            for (String resource : List.of(EVENTS, ORGANIZERS)) {
                for (String action : List.of("approve", "reject")) {
                    String path = resource + "/" + id + "/" + action;
                    assertThat(call(token, "POST", path, Map.of("note", "Lý do")).statusCode())
                            .as(path)
                            .isEqualTo(403);
                }
            }
        }
    }

    @Test
    void AC3_approvalPublishesEventAndReplayKeepsOneAuditEntry() throws Exception {
        UUID adminId = user("admin");
        String admin = jwt.issue(adminId, "admin");
        JsonNode event = submitted(approvedOwner());
        String id = event.path("id").asText();
        String slug = event.path("slug").asText();
        assertThat(publicSlugs()).doesNotContain(slug);
        assertThat(body(call(admin, "GET", EVENTS + "?status=review", null), 200).toString())
                .contains(id);
        assertThat(
                        body(call(admin, "GET", EVENTS + "/" + id, null), 200)
                                .path("event")
                                .path("id")
                                .asText())
                .isEqualTo(id);

        String path = EVENTS + "/" + id + "/approve";
        assertThat(call(admin, "POST", path, null).statusCode()).isEqualTo(204);
        assertThat(publicSlugs()).contains(slug);
        assertAudit(id, adminId, "event", "approve", null);
        problem(call(admin, "POST", path, null), 409, "invalid_state_transition");

        UUID source =
                jdbc.queryForObject(
                        "SELECT source_event_id FROM app.audit_logs WHERE target_id = ?",
                        UUID.class,
                        UUID.fromString(id));
        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(completedPublications(source)).isEqualTo(1));
        String serialized =
                jdbc.queryForObject(
                        """
SELECT serialized_event FROM app.event_publication
WHERE serialized_event::jsonb ->> 'sourceEventId' = ? AND listener_id LIKE '%AuditLog.onEventReviewed%'
""",
                        String.class, source.toString());
        EventReviewed eventToReplay = json.readValue(serialized, EventReviewed.class);
        transaction.executeWithoutResult(status -> publisher.publishEvent(eventToReplay));
        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(
                        () -> {
                            assertThat(completedPublications(source)).isEqualTo(2);
                            assertThat(auditCount(id)).isEqualTo(1);
                        });
    }

    @Test
    void rejectionRequiresTrimmedNoteAndOwnerCanEditAndSubmitAgain() throws Exception {
        UUID actor = user("admin");
        String admin = jwt.issue(actor, "admin");
        String owner = approvedOwner();
        String id = submitted(owner).path("id").asText();
        String reject = EVENTS + "/" + id + "/reject";
        problem(call(admin, "POST", reject, null), 400, "review_note_required");
        problem(call(admin, "POST", reject, Map.of("note", "   ")), 400, "review_note_required");
        problem(
                call(admin, "POST", reject, Map.of("note", "a".repeat(1001))),
                400,
                "review_note_required");
        assertThat(auditCount(id)).isZero();
        assertThat(call(admin, "POST", reject, Map.of("note", "  Bổ sung mô tả  ")).statusCode())
                .isEqualTo(204);

        JsonNode draft = body(call(owner, "GET", ORG_EVENTS + "/" + id, null), 200);
        assertThat(draft.path("status").asText()).isEqualTo("draft");
        assertThat(draft.path("reviewNote").asText()).isEqualTo("Bổ sung mô tả");
        assertAudit(id, actor, "event", "reject", "Bổ sung mô tả");
        problem(
                call(admin, "POST", reject, Map.of("note", "Thử lại")),
                409,
                "invalid_state_transition");
        body(call(owner, "PATCH", ORG_EVENTS + "/" + id, Map.of("description", "Đã bổ sung")), 200);
        JsonNode submitted =
                body(call(owner, "POST", ORG_EVENTS + "/" + id + "/submit", null), 200);
        assertThat(submitted.path("status").asText()).isEqualTo("review");
        assertThat(
                        submitted.path("reviewNote").isMissingNode()
                                || submitted.path("reviewNote").isNull())
                .isTrue();
    }

    @Test
    void pendingOrganizerCanCreateEventsAfterApprovalAndRejectedOrganizerSeesNote()
            throws Exception {
        UUID actor = user("admin");
        String admin = jwt.issue(actor, "admin");
        String owner = jwt.issue(user("buyer"), "buyer");
        String rejected = jwt.issue(user("organizer"), "organizer");
        String id = register(owner);
        String rejectedId = register(rejected);

        assertThat(body(call(admin, "GET", ORGANIZERS + "?status=pending", null), 200).toString())
                .contains(id, rejectedId);
        problem(call(owner, "POST", ORG_EVENTS, DRAFT), 403, "organizer_not_approved");
        assertThat(call(admin, "POST", ORGANIZERS + "/" + id + "/approve", null).statusCode())
                .isEqualTo(204);
        body(call(owner, "POST", ORG_EVENTS, DRAFT), 201);
        assertAudit(id, actor, "organizer", "approve", null);

        String path = ORGANIZERS + "/" + rejectedId + "/reject";
        problem(call(admin, "POST", path, Map.of()), 400, "review_note_required");
        assertThat(call(admin, "POST", path, Map.of("note", "  Thiếu thông tin  ")).statusCode())
                .isEqualTo(204);
        JsonNode profile = body(call(rejected, "GET", ORG_PROFILE + "/me", null), 200);
        assertThat(profile.path("status").asText()).isEqualTo("rejected");
        assertThat(profile.path("reviewNote").asText()).isEqualTo("Thiếu thông tin");
        assertAudit(rejectedId, actor, "organizer", "reject", "Thiếu thông tin");

        JsonNode first = body(call(admin, "GET", AUDIT + "?limit=1", null), 200);
        assertThat(first.path("items").size()).isEqualTo(1);
        JsonNode next =
                body(
                        call(
                                admin,
                                "GET",
                                AUDIT + "?limit=1&cursor=" + first.path("nextCursor").asText(),
                                null),
                        200);
        assertThat(next.path("items").size()).isEqualTo(1);
        assertThat(next.path("items").get(0).path("id"))
                .isNotEqualTo(first.path("items").get(0).path("id"));
    }

    @Test
    void twoAdminsRacingProduceOneSuccessAndOneAuditEntry() throws Exception {
        String id = submitted(approvedOwner()).path("id").asText();
        String path = EVENTS + "/" + id + "/approve";
        UUID firstActor = user("admin");
        UUID secondActor = user("admin");
        var ready = new CountDownLatch(2);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> race(firstActor, path, ready));
            var second = pool.submit(() -> race(secondActor, path, ready));
            var responses = List.of(first.get(), second.get());
            assertThat(responses.stream().map(HttpResponse::statusCode))
                    .containsExactlyInAnyOrder(204, 409);
            UUID winner = responses.getFirst().statusCode() == 204 ? firstActor : secondActor;
            problem(
                    responses.stream()
                            .filter(response -> response.statusCode() == 409)
                            .findFirst()
                            .orElseThrow(),
                    409,
                    "invalid_state_transition");
            assertAudit(id, winner, "event", "approve", null);
        }
    }

    @Test
    void rolledBackTransitionProducesNeitherPublicationNorAudit() throws Exception {
        UUID actor = user("admin");
        String id = submitted(approvedOwner()).path("id").asText();
        transaction.executeWithoutResult(
                status -> {
                    catalog.review(UUID.fromString(id), actor, null);
                    status.setRollbackOnly();
                });
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM app.events WHERE id = ?",
                                String.class,
                                UUID.fromString(id)))
                .isEqualTo("review");
        await().during(Duration.ofMillis(300))
                .atMost(Duration.ofSeconds(5))
                .untilAsserted(
                        () -> {
                            assertThat(auditCount(id)).isZero();
                            assertThat(
                                            jdbc.queryForObject(
                                                    """
SELECT count(*) FROM app.event_publication WHERE serialized_event::jsonb ->> 'targetId' = ?
""",
                                                    Integer.class,
                                                    id))
                                    .isZero();
                        });
    }

    private HttpResponse<String> race(UUID actor, String path, CountDownLatch ready)
            throws Exception {
        String token = jwt.issue(actor, "admin");
        ready.countDown();
        ready.await();
        return call(token, "POST", path, null);
    }

    @Test
    void holdsRequireApprovalAndOnlyTheOwnerCanEditTicketTypes() throws Exception {
        String owner = approvedOwner();
        String anotherOwner = approvedOwner();
        String admin = jwt.issue(user("admin"), "admin");
        String buyer = jwt.issue(user("buyer"), "buyer");
        String event = body(call(owner, "POST", ORG_EVENTS, DRAFT), 201).path("id").asText();
        var now = java.time.OffsetDateTime.now();
        String showtime =
                body(
                                call(
                                        owner,
                                        "POST",
                                        ORG_EVENTS + "/" + event + "/showtimes",
                                        Map.of(
                                                "venue",
                                                Map.of(
                                                        "name",
                                                        "Nhà hát",
                                                        "address",
                                                        "1 Tràng Tiền",
                                                        "city",
                                                        "Hà Nội"),
                                                "startsAt",
                                                now.plusDays(2).toString(),
                                                "endsAt",
                                                now.plusDays(2).plusHours(2).toString(),
                                                "saleStartsAt",
                                                now.minusHours(1).toString(),
                                                "saleEndsAt",
                                                now.plusDays(1).toString(),
                                                "queueEnabled",
                                                false)),
                                201)
                        .path("id")
                        .asText();
        String path = "/org/showtimes/" + showtime + "/ticket-types";
        String ticket =
                body(
                                call(
                                        owner,
                                        "POST",
                                        path,
                                        Map.of(
                                                "name",
                                                "Phổ thông",
                                                "description",
                                                "Chỗ đứng",
                                                "price",
                                                50000,
                                                "totalQty",
                                                10,
                                                "maxPerOrder",
                                                2,
                                                "saleStartsAt",
                                                now.minusHours(1).toString(),
                                                "saleEndsAt",
                                                now.plusDays(1).toString())),
                                201)
                        .path("id")
                        .asText();
        String typePath = "/org/ticket-types/" + ticket;
        var hold =
                Map.of(
                        "showtimeId",
                        showtime,
                        "items",
                        List.of(Map.of("ticketTypeId", ticket, "qty", 1)));
        assertThat(call(anotherOwner, "PATCH", typePath, Map.of("price", 0)).statusCode())
                .isEqualTo(404);
        problem(call(buyer, "POST", "/holds", hold), 409, "sale_not_open");
        assertThat(
                        body(call(owner, "PATCH", typePath, Map.of("price", 0)), 200)
                                .path("price")
                                .asLong())
                .isZero();
        body(call(owner, "POST", ORG_EVENTS + "/" + event + "/submit", null), 200);
        problem(call(buyer, "POST", "/holds", hold), 409, "sale_not_open");
        problem(call(owner, "PATCH", typePath, Map.of("totalQty", 12)), 409, "event_not_editable");
        var detail = body(call(admin, "GET", EVENTS + "/" + event, null), 200);
        assertThat(detail.path("ticketTypeCount").asInt()).isEqualTo(1);
        assertThat(detail.path("ticketTotalQty").asLong()).isEqualTo(10);
        assertThat(call(admin, "POST", EVENTS + "/" + event + "/approve", null).statusCode())
                .isEqualTo(204);
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(
                        () ->
                                assertThat(call(buyer, "POST", "/holds", hold).statusCode())
                                        .isEqualTo(201));
        problem(call(owner, "PATCH", typePath, Map.of("price", 2000)), 409, "ticket_type_locked");
        problem(call(owner, "DELETE", typePath, null), 409, "ticket_type_locked");
    }

    private int completedPublications(UUID source) {
        return jdbc.queryForObject(
                """
SELECT count(*) FROM app.event_publication
WHERE serialized_event::jsonb ->> 'sourceEventId' = ? AND listener_id LIKE '%AuditLog.onEventReviewed%' AND completion_date IS NOT NULL
""",
                Integer.class, source.toString());
    }

    private int auditCount(String id) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM app.audit_logs WHERE target_id = ?",
                Integer.class,
                UUID.fromString(id));
    }

    private void assertAudit(String id, UUID actor, String type, String action, String note) {
        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(
                        () -> {
                            assertThat(auditCount(id)).isEqualTo(1);
                            assertThat(
                                            jdbc.queryForMap(
                                                    """
SELECT actor_user_id, target_type, action, note FROM app.audit_logs WHERE target_id = ?
""",
                                                    UUID.fromString(id)))
                                    .containsEntry("actor_user_id", actor)
                                    .containsEntry("target_type", type)
                                    .containsEntry("action", action)
                                    .containsEntry("note", note);
                        });
    }

    private String publicSlugs() throws Exception {
        return body(call(null, "GET", "/events?limit=48", null), 200).path("items").toString();
    }

    private JsonNode submitted(String owner) throws Exception {
        String id = body(call(owner, "POST", ORG_EVENTS, DRAFT), 201).path("id").asText();
        return body(call(owner, "POST", ORG_EVENTS + "/" + id + "/submit", null), 200);
    }

    private String approvedOwner() throws Exception {
        String owner = jwt.issue(user("organizer"), "organizer");
        String id = register(owner);
        jdbc.update(
                "UPDATE app.organizers SET status = 'approved' WHERE id = ?", UUID.fromString(id));
        return owner;
    }

    private String register(String token) throws Exception {
        return body(call(token, "POST", ORG_PROFILE, Map.of("name", "Ban tổ chức mới")), 201)
                .path("id")
                .asText();
    }

    private UUID user(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO app.users (id, email, name, role) VALUES (?, ?, 'Test', ?)",
                id,
                id + "@example.test",
                role);
        return id;
    }

    private void problem(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(body(response, status).path("code").asText()).isEqualTo(code);
    }

    private JsonNode body(HttpResponse<String> response, int status) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return json.readTree(response.body());
    }

    private HttpResponse<String> call(String token, String method, String path, Object payload)
            throws Exception {
        var request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
                        .timeout(Duration.ofSeconds(10));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if ("POST".equals(method)) {
            request.header("Idempotency-Key", UUID.randomUUID().toString());
        }
        if (payload == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .method(
                            method,
                            HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload)));
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
