package vn.ticketbox.catalog;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ticketbox.api.model.OrgEvent;
import vn.ticketbox.api.model.OrgEventInput;
import vn.ticketbox.api.model.OrgEventPatch;
import vn.ticketbox.api.model.OrgShowtime;
import vn.ticketbox.api.model.OrgShowtimeInput;
import vn.ticketbox.api.model.OrgShowtimePatch;
import vn.ticketbox.api.model.OrgVenue;
import vn.ticketbox.catalog.internal.CoverStorage;
import vn.ticketbox.platform.id.UuidV7;

@Service
public class EventService {
    private static final int MAX_COVER_BYTES = 5 * 1024 * 1024;

    private final RowMapper<OrgEvent> eventMapper;

    private static final String SHOWTIMES =
            """
            SELECT s.*, v.name, v.address, v.city
            FROM app.showtimes s JOIN app.venues v ON v.id = s.venue_id
            """;

    private static final RowMapper<OrgShowtime> SHOWTIME =
            (row, index) ->
                    new OrgShowtime(
                            new OrgVenue(
                                    row.getString("name"),
                                    row.getString("address"),
                                    row.getString("city")),
                            row.getObject("starts_at", OffsetDateTime.class),
                            row.getObject("ends_at", OffsetDateTime.class),
                            row.getObject("sale_starts_at", OffsetDateTime.class),
                            row.getObject("sale_ends_at", OffsetDateTime.class),
                            row.getBoolean("queue_enabled"),
                            row.getObject("id", UUID.class));

    private final NamedParameterJdbcTemplate jdbc;
    private final CoverStorage covers;
    private final TransactionTemplate coverWrite;

    private final ApplicationEventPublisher events;
    private final vn.ticketbox.inventory.api.InventoryPort inventoryPort;
    private final vn.ticketbox.queue.api.QueuePort queuePort;

    EventService(
            NamedParameterJdbcTemplate jdbc,
            CoverStorage covers,
            PlatformTransactionManager transactions,
            ApplicationEventPublisher events,
            vn.ticketbox.inventory.api.InventoryPort inventoryPort,
            vn.ticketbox.queue.api.QueuePort queuePort) {
        this.jdbc = jdbc;
        this.covers = covers;
        this.eventMapper =
                (row, index) ->
                        new OrgEvent(
                                        row.getString("title"),
                                        row.getString("category"),
                                        row.getString("description"),
                                        row.getObject("id", UUID.class),
                                        row.getString("slug"),
                                        OrgEvent.StatusEnum.fromValue(row.getString("status")))
                                .coverUrl(covers.publicUrl(row.getString("cover_url")))
                                .reviewNote(row.getString("review_note"));
        this.coverWrite = new TransactionTemplate(transactions);
        this.events = events;
        this.inventoryPort = inventoryPort;
        this.queuePort = queuePort;
    }

    public record DashboardShowtime(
            UUID id,
            String title,
            OrgEvent.StatusEnum status,
            OffsetDateTime startsAt,
            OffsetDateTime saleStartsAt,
            OffsetDateTime saleEndsAt) {}

    public Optional<DashboardShowtime> dashboardShowtime(List<UUID> organizers, UUID id) {
        if (organizers.isEmpty()) return Optional.empty();
        return jdbc
                .query(
                        """
SELECT s.id, e.title, e.status, s.starts_at, s.sale_starts_at, s.sale_ends_at
FROM app.showtimes s JOIN app.events e ON e.id = s.event_id
WHERE s.id = :id AND e.organizer_id IN (:organizers)
""",
                        Map.of("id", id, "organizers", organizers),
                        (row, index) ->
                                new DashboardShowtime(
                                        id,
                                        row.getString("title"),
                                        OrgEvent.StatusEnum.fromValue(row.getString("status")),
                                        row.getObject("starts_at", OffsetDateTime.class),
                                        row.getObject("sale_starts_at", OffsetDateTime.class),
                                        row.getObject("sale_ends_at", OffsetDateTime.class)))
                .stream()
                .findFirst();
    }

    public record TicketShowtime(UUID id, OrgEvent.StatusEnum status, OffsetDateTime startsAt) {}

    public List<TicketShowtime> ticketShowtimes(
            List<UUID> organizers, UUID showtime, boolean lock) {
        if (organizers.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                """
                SELECT s.id, s.starts_at, e.status FROM app.showtimes s
                JOIN app.events e ON e.id = s.event_id
                WHERE e.organizer_id IN (:organizers)
                  AND (CAST(:showtime AS uuid) IS NULL OR s.id = :showtime)
                ORDER BY e.id, s.id
                """
                        + (lock ? " FOR UPDATE OF e" : ""),
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource(
                                "organizers", organizers)
                        .addValue("showtime", showtime),
                (row, index) ->
                        new TicketShowtime(
                                row.getObject("id", UUID.class),
                                OrgEvent.StatusEnum.fromValue(row.getString("status")),
                                row.getObject("starts_at", OffsetDateTime.class)));
    }

    @org.springframework.context.event.EventListener(
            org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void enableExistingPublishedShowtimes() {
        jdbc.getJdbcTemplate()
                .query(
                        SHOWTIMES
                                + """
                                  WHERE EXISTS (SELECT 1 FROM app.events e WHERE e.id = s.event_id
                                      AND e.status = 'published')
                                  """,
                        SHOWTIME)
                .forEach(this::configurePublishedShowtime);
    }

    @org.springframework.modulith.ApplicationModuleListener
    public void enablePublishedShowtimes(EventReviewed review) {
        if ("approve".equals(review.action())) {
            eventShowtimes(review.targetId()).forEach(this::configurePublishedShowtime);
        }
    }

    private void configurePublishedShowtime(OrgShowtime showtime) {
        String id = showtime.getId().toString();
        boolean enabled = Boolean.TRUE.equals(showtime.getQueueEnabled());
        inventoryPort.setShowtimesBookable(
                ticketbox.inventory.v1.SetShowtimesBookableRequest.newBuilder()
                        .addShowtimeId(id)
                        .setQueueRequired(enabled)
                        .build());
        queuePort.configureShowtime(
                ticketbox.queue.v1.ConfigureShowtimeRequest.newBuilder()
                        .setShowtimeId(id)
                        .setRequestId("published:" + id)
                        .setQueueEnabled(enabled)
                        .setSaleStartsAtEpochMillis(
                                showtime.getSaleStartsAt().toInstant().toEpochMilli())
                        .setSaleEndsAtEpochMillis(
                                showtime.getSaleEndsAt().toInstant().toEpochMilli())
                        .build());
    }

    public record ReviewItem(UUID id, String title, UUID organizerId, OffsetDateTime submittedAt) {}

    public record ReviewDetail(OrgEvent event, UUID organizerId, List<OrgShowtime> showtimes) {}

    public List<ReviewItem> awaitingReview() {
        return jdbc.getJdbcTemplate()
                .query(
                        "SELECT id, title, organizer_id, submitted_at FROM app.events WHERE status"
                                + " = 'review' ORDER BY submitted_at, id",
                        (row, index) ->
                                new ReviewItem(
                                        row.getObject("id", UUID.class),
                                        row.getString("title"),
                                        row.getObject("organizer_id", UUID.class),
                                        row.getObject("submitted_at", OffsetDateTime.class)));
    }

    @Transactional(readOnly = true)
    public ReviewDetail reviewDetail(UUID id) {
        var event =
                jdbc
                        .getJdbcTemplate()
                        .query(
                                "SELECT * FROM app.events WHERE id = ?",
                                (row, index) ->
                                        new ReviewDetail(
                                                eventMapper.mapRow(row, index),
                                                row.getObject("organizer_id", UUID.class),
                                                List.of()),
                                id)
                        .stream()
                        .findFirst()
                        .orElseThrow(EventService::notFound);
        return new ReviewDetail(event.event(), event.organizerId(), eventShowtimes(id));
    }

    @Transactional
    public void review(UUID id, UUID actor, String rejectionNote) {
        boolean approve = rejectionNote == null;
        int changed =
                jdbc.getJdbcTemplate()
                        .update(
                                "UPDATE app.events SET status = ?, review_note = ? WHERE id = ? AND"
                                        + " status = 'review'",
                                approve ? "published" : "draft",
                                rejectionNote,
                                id);
        if (changed != 1) {
            throw new CatalogException(
                    HttpStatus.CONFLICT,
                    "invalid_state_transition",
                    "The event must be awaiting review.");
        }
        events.publishEvent(
                new EventReviewed(
                        UuidV7.next(),
                        id,
                        approve ? "approve" : "reject",
                        actor,
                        rejectionNote,
                        Instant.now()));
    }

    public List<OrgEvent> list(List<UUID> scope) {
        if (scope.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                "SELECT * FROM app.events WHERE organizer_id IN (:scope) ORDER BY id DESC",
                Map.of("scope", scope),
                eventMapper);
    }

    public OrgEvent get(List<UUID> scope, UUID id) {
        return findEvent(scope, id, false);
    }

    @Transactional
    public OrgEvent create(UUID organizer, OrgEventInput input) {
        String title = requireText(input.getTitle());
        String category = requireText(input.getCategory());
        String base = slug(title);
        UUID id = UuidV7.next();
        for (int suffix = 1; ; suffix++) {
            String candidate = suffix == 1 ? base : base + "-" + suffix;
            var inserted =
                    jdbc.getJdbcTemplate()
                            .query(
                                    """
INSERT INTO app.events (id, organizer_id, slug, title, category, description, status)
VALUES (?, ?, ?, ?, ?, ?, 'draft')
ON CONFLICT (slug) DO NOTHING RETURNING *
""",
                                    eventMapper,
                                    id,
                                    organizer,
                                    candidate,
                                    title,
                                    category,
                                    input.getDescription());
            if (!inserted.isEmpty()) {
                return inserted.getFirst();
            }
        }
    }

    @Transactional
    public OrgEvent update(List<UUID> scope, UUID id, OrgEventPatch input) {
        OrgEvent current = requireDraft(scope, id);
        return jdbc.getJdbcTemplate()
                .queryForObject(
                        "UPDATE app.events SET title = ?, category = ?, description = ? WHERE id ="
                                + " ? RETURNING *",
                        eventMapper,
                        requireText(
                                Objects.requireNonNullElse(input.getTitle(), current.getTitle())),
                        requireText(
                                Objects.requireNonNullElse(
                                        input.getCategory(), current.getCategory())),
                        Objects.requireNonNullElse(
                                input.getDescription(), current.getDescription()),
                        id);
    }

    @Transactional
    public void delete(List<UUID> scope, UUID id) {
        requireDraft(scope, id);
        jdbc.getJdbcTemplate().update("DELETE FROM app.events WHERE id = ?", id);
    }

    @Transactional
    public OrgEvent submit(List<UUID> scope, UUID id) {
        requireDraft(scope, id);
        return jdbc.getJdbcTemplate()
                .queryForObject(
                        "UPDATE app.events SET status = 'review', submitted_at = now(), review_note"
                                + " = NULL WHERE id = ? RETURNING *",
                        eventMapper,
                        id);
    }

    @Transactional(readOnly = true)
    public List<OrgShowtime> showtimes(List<UUID> scope, UUID event) {
        get(scope, event);
        return eventShowtimes(event);
    }

    private List<OrgShowtime> eventShowtimes(UUID event) {
        return jdbc.getJdbcTemplate()
                .query(
                        SHOWTIMES + "WHERE s.event_id = ? ORDER BY s.starts_at, s.id",
                        SHOWTIME,
                        event);
    }

    @Transactional
    public OrgShowtime createShowtime(List<UUID> scope, UUID event, OrgShowtimeInput input) {
        requireDraft(scope, event);
        Schedule schedule =
                schedule(
                        input.getStartsAt(),
                        input.getEndsAt(),
                        input.getSaleStartsAt(),
                        input.getSaleEndsAt());
        UUID id = UuidV7.next();
        jdbc.getJdbcTemplate()
                .update(
                        """
INSERT INTO app.showtimes
    (venue_id, starts_at, ends_at, sale_starts_at, sale_ends_at, queue_enabled, id, event_id)
VALUES (?, ?, ?, ?, ?, ?, ?, ?)
""",
                        venue(input.getVenue()),
                        schedule.start(),
                        schedule.end(),
                        schedule.saleStart(),
                        schedule.saleEnd(),
                        input.getQueueEnabled(),
                        id,
                        event);
        return showtime(id);
    }

    @Transactional
    public OrgShowtime updateShowtime(List<UUID> scope, UUID id, OrgShowtimePatch input) {
        requireDraft(scope, showtimeEvent(id));
        OrgShowtime current = showtime(id);
        Schedule schedule =
                schedule(
                        Objects.requireNonNullElse(input.getStartsAt(), current.getStartsAt()),
                        Objects.requireNonNullElse(input.getEndsAt(), current.getEndsAt()),
                        Objects.requireNonNullElse(
                                input.getSaleStartsAt(), current.getSaleStartsAt()),
                        Objects.requireNonNullElse(input.getSaleEndsAt(), current.getSaleEndsAt()));
        jdbc.getJdbcTemplate()
                .update(
                        """
                        UPDATE app.showtimes SET venue_id = COALESCE(?, venue_id), starts_at = ?,
                            ends_at = ?, sale_starts_at = ?, sale_ends_at = ?, queue_enabled = ?
                        WHERE id = ?
                        """,
                        input.getVenue() == null ? null : venue(input.getVenue()),
                        schedule.start(),
                        schedule.end(),
                        schedule.saleStart(),
                        schedule.saleEnd(),
                        Objects.requireNonNullElse(
                                input.getQueueEnabled(), current.getQueueEnabled()),
                        id);
        return showtime(id);
    }

    @Transactional
    public void deleteShowtime(List<UUID> scope, UUID id) {
        requireDraft(scope, showtimeEvent(id));
        if (jdbc.getJdbcTemplate().update("DELETE FROM app.showtimes WHERE id = ?", id) == 0) {
            throw notFound();
        }
    }

    @Transactional(propagation = Propagation.NEVER)
    public OrgEvent cover(List<UUID> scope, UUID event, byte[] bytes) {
        requireDraft(scope, event, false);
        String contentType = coverType(bytes);
        String key = "event-covers/" + UuidV7.next() + "." + contentType.substring(6);
        covers.store(key, contentType, bytes);
        try {
            return coverWrite.execute(
                    status -> {
                        requireDraft(scope, event);
                        return jdbc.getJdbcTemplate()
                                .queryForObject(
                                        """
                                        UPDATE app.events SET cover_url = ? WHERE id = ?
                                        RETURNING *
                                        """,
                                        eventMapper,
                                        key,
                                        event);
                    });
        } catch (CatalogException failure) {
            // The upload succeeded, but the event stopped being editable before the write.
            try {
                covers.delete(key);
            } catch (RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private OrgEvent findEvent(List<UUID> scope, UUID id, boolean lock) {
        if (scope.isEmpty()) {
            throw notFound();
        }
        return jdbc
                .query(
                        "SELECT * FROM app.events WHERE id = :id AND organizer_id IN (:scope)"
                                + (lock ? " FOR UPDATE" : ""),
                        Map.of("id", id, "scope", scope),
                        eventMapper)
                .stream()
                .findFirst()
                .orElseThrow(EventService::notFound);
    }

    private OrgEvent requireDraft(List<UUID> scope, UUID id) {
        return requireDraft(scope, id, true);
    }

    private OrgEvent requireDraft(List<UUID> scope, UUID id, boolean lock) {
        OrgEvent event = findEvent(scope, id, lock);
        if (event.getStatus() != OrgEvent.StatusEnum.DRAFT) {
            throw new CatalogException(
                    HttpStatus.CONFLICT, "event_not_editable", "Only draft events can be edited.");
        }
        return event;
    }

    private UUID showtimeEvent(UUID id) {
        return jdbc
                .getJdbcTemplate()
                .query(
                        "SELECT event_id FROM app.showtimes WHERE id = ?",
                        (row, index) -> row.getObject(1, UUID.class),
                        id)
                .stream()
                .findFirst()
                .orElseThrow(EventService::notFound);
    }

    private OrgShowtime showtime(UUID id) {
        return jdbc.getJdbcTemplate().query(SHOWTIMES + "WHERE s.id = ?", SHOWTIME, id).stream()
                .findFirst()
                .orElseThrow(EventService::notFound);
    }

    private UUID venue(OrgVenue venue) {
        return jdbc.getJdbcTemplate()
                .queryForObject(
                        """
INSERT INTO app.venues (id, name, address, city) VALUES (?, ?, ?, ?)
ON CONFLICT (name, address, city) DO UPDATE SET name = EXCLUDED.name RETURNING id
""",
                        UUID.class,
                        UuidV7.next(),
                        requireText(venue.getName()),
                        requireText(venue.getAddress()),
                        requireText(venue.getCity()));
    }

    private static Schedule schedule(
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            OffsetDateTime saleStartsAt,
            OffsetDateTime saleEndsAt) {
        var schedule =
                new Schedule(
                        startsAt.truncatedTo(ChronoUnit.MICROS),
                        endsAt.truncatedTo(ChronoUnit.MICROS),
                        saleStartsAt.truncatedTo(ChronoUnit.MICROS),
                        saleEndsAt.truncatedTo(ChronoUnit.MICROS));
        if (!schedule.end().isAfter(schedule.start())
                || !schedule.saleStart().isBefore(schedule.saleEnd())
                || schedule.saleEnd().isAfter(schedule.start())) {
            throw new CatalogException(
                    HttpStatus.BAD_REQUEST,
                    "invalid_schedule",
                    "The sales window must end by the show start, and both intervals must have"
                            + " positive duration.");
        }
        return schedule;
    }

    private record Schedule(
            OffsetDateTime start,
            OffsetDateTime end,
            OffsetDateTime saleStart,
            OffsetDateTime saleEnd) {}

    private static String slug(String title) {
        String slug =
                VietnameseText.normalize(title)
                        .replaceAll("[^a-z0-9]+", "-")
                        .replaceAll("^-|-$", "");
        return switch (slug) {
            case "" -> "su-kien";
            case "featured" -> "featured-event";
            default -> slug;
        };
    }

    private static CatalogException notFound() {
        return new CatalogException(HttpStatus.NOT_FOUND, "http_404", "Resource not found.");
    }

    private static String requireText(String value) {
        if (value.isBlank()) {
            throw new CatalogException(
                    HttpStatus.BAD_REQUEST, "http_400", "Required text must not be blank.");
        }
        return value.strip();
    }

    private static String coverType(byte[] bytes) {
        if (bytes.length > MAX_COVER_BYTES) {
            throw CatalogException.invalidUpload();
        }
        if (signature(bytes, 0, new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff})) {
            return "image/jpeg";
        }
        if (signature(
                bytes, 0, new byte[] {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a})) {
            return "image/png";
        }
        if (signature(bytes, 0, "RIFF".getBytes(StandardCharsets.US_ASCII))
                && signature(bytes, 8, "WEBP".getBytes(StandardCharsets.US_ASCII))) {
            return "image/webp";
        }
        throw CatalogException.invalidUpload();
    }

    private static boolean signature(byte[] bytes, int offset, byte[] magic) {
        return bytes.length >= offset + magic.length
                && Arrays.equals(bytes, offset, offset + magic.length, magic, 0, magic.length);
    }
}
