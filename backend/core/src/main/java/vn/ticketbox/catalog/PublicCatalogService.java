package vn.ticketbox.catalog;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import vn.ticketbox.api.model.PublicEventCard;
import vn.ticketbox.api.model.PublicEventDetail;
import vn.ticketbox.api.model.PublicEventPage;
import vn.ticketbox.api.model.PublicSaleStatus;
import vn.ticketbox.api.model.PublicShowtime;
import vn.ticketbox.api.model.PublicVenue;

@Service
public class PublicCatalogService {
    private static final OffsetDateTime UNSCHEDULED = OffsetDateTime.parse("9999-12-31T00:00:00Z");
    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final CatalogInventory catalogInventory;
    private final vn.ticketbox.catalog.internal.CoverStorage covers;

    PublicCatalogService(
            vn.ticketbox.catalog.internal.CoverStorage covers,
            NamedParameterJdbcTemplate jdbc,
            Clock clock,
            CatalogInventory catalogInventory) {
        this.jdbc = jdbc;
        this.covers = covers;
        this.clock = clock;
        this.catalogInventory = catalogInventory;
    }

    public PublicEventPage list(
            String category, String city, String price, String when, String cursor, int limit) {
        var position = cursor == null ? null : Position.decode(cursor);
        var now = position == null ? clock.instant().atOffset(ZoneOffset.UTC) : position.asOf();
        var cards =
                query(
                        category,
                        city,
                        PriceFilter.from(price),
                        when,
                        position,
                        now,
                        limit + 1,
                        false);
        var page = cards.subList(0, Math.min(cards.size(), limit));
        String next =
                cards.size() > limit
                        ? new Position(
                                        now,
                                        page.getLast().sortAt(),
                                        page.getLast().card().getSlug())
                                .encode()
                        : null;
        catalogInventory.populateSoldOut(
                page.stream()
                        .collect(
                                java.util.stream.Collectors.toMap(
                                        RankedCard::id, RankedCard::card)),
                clock.instant().atOffset(ZoneOffset.UTC));
        return new PublicEventPage(page.stream().map(RankedCard::card).toList(), next);
    }

    public PublicEventCard featured() {
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        var featured =
                query(null, null, null, "all", null, now, 1, true).stream()
                        .findFirst()
                        .orElseThrow(PublicCatalogService::notFound);
        catalogInventory.populateSoldOut(java.util.Map.of(featured.id(), featured.card()), now);
        return featured.card();
    }

    private List<RankedCard> query(
            String category,
            String city,
            PriceFilter price,
            String when,
            Position position,
            OffsetDateTime now,
            int limit,
            boolean featured) {
        var parameters =
                new MapSqlParameterSource("now", now)
                        .addValue("limit", limit)
                        .addValue("unscheduled", UNSCHEDULED);
        var showtimeFilters = new StringBuilder();
        var eventFilters = new StringBuilder();
        if (city != null && !city.isBlank()) {
            showtimeFilters.append(" AND v.city = :city");
            parameters.addValue("city", city);
        }
        var window = CatalogDateWindow.from(now, when);
        if (window != null) {
            showtimeFilters.append(" AND st.starts_at >= :from AND st.starts_at < :to");
            parameters.addValue("from", window.start()).addValue("to", window.end());
        }
        if (!showtimeFilters.isEmpty() || featured) {
            eventFilters.append(" AND s.starts_at IS NOT NULL");
        }
        if (category != null && !category.isBlank()) {
            eventFilters.append(" AND e.category = :category");
            parameters.addValue("category", category);
        }
        if (price != null) {
            eventFilters.append(" AND ").append(price.expression("e.min_price"));
        }
        if (position != null) {
            eventFilters.append(
                    " AND (COALESCE(s.starts_at, :unscheduled), e.slug) > (:after, :slug)");
            parameters.addValue("after", position.sortAt()).addValue("slug", position.slug());
        }
        return jdbc.query(
                """
                SELECT e.id, e.slug, e.title, e.category, e.cover_url, e.min_price,
                       s.city, s.starts_at, s.sale_starts_at, s.sale_ends_at,
                       COALESCE(s.starts_at, :unscheduled) AS sort_at
                FROM app.events e
                LEFT JOIN LATERAL (
                    SELECT v.city, st.starts_at, st.sale_starts_at, st.sale_ends_at
                    FROM app.showtimes st JOIN app.venues v ON v.id = st.venue_id
                    WHERE st.event_id = e.id AND st.starts_at >= :now %s
                    ORDER BY st.starts_at, st.id
                    LIMIT 1
                ) s ON TRUE
                WHERE e.status = 'published' %s
                ORDER BY sort_at, e.slug
                LIMIT :limit
                """
                        .formatted(showtimeFilters, eventFilters),
                parameters,
                (row, index) -> {
                    var saleStart = row.getObject("sale_starts_at", OffsetDateTime.class);
                    var status =
                            status(
                                    now,
                                    saleStart,
                                    row.getObject("sale_ends_at", OffsetDateTime.class));
                    var card =
                            new PublicEventCard(
                                            row.getString("slug"),
                                            row.getString("title"),
                                            row.getString("category"),
                                            row.getString("city"),
                                            covers.publicUrl(row.getString("cover_url")),
                                            row.getObject("starts_at", OffsetDateTime.class),
                                            status)
                                    .minPrice(row.getObject("min_price", Long.class));
                    if (status == PublicSaleStatus.UPCOMING_SALE) {
                        card.setSaleStartsAt(saleStart);
                    }
                    return new RankedCard(
                            row.getObject("id", UUID.class),
                            card,
                            row.getObject("sort_at", OffsetDateTime.class));
                });
    }

    public String slugForShowtime(UUID showtimeId) {
        return jdbc
                .query(
                        """
                        SELECT e.slug FROM app.events e
                        JOIN app.showtimes s ON s.event_id = e.id
                        WHERE s.id = :showtime AND e.status = 'published'
                        """,
                        new MapSqlParameterSource("showtime", showtimeId),
                        (row, index) -> row.getString("slug"))
                .stream()
                .findFirst()
                .orElseThrow(PublicCatalogService::notFound);
    }

    public Detail detail(String slug) {
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        var events =
                jdbc.query(
                        """
                        SELECT id, organizer_id, slug, title, category, description, cover_url
                        FROM app.events WHERE slug = :slug AND status = 'published'
                        """,
                        new MapSqlParameterSource("slug", slug),
                        (row, index) ->
                                new EventInfo(
                                        row.getObject("id", UUID.class),
                                        row.getObject("organizer_id", UUID.class),
                                        row.getString("slug"),
                                        row.getString("title"),
                                        row.getString("category"),
                                        row.getString("description"),
                                        covers.publicUrl(row.getString("cover_url"))));
        var event = events.stream().findFirst().orElseThrow(PublicCatalogService::notFound);
        var showtimes =
                jdbc.query(
                        """
                        SELECT s.id, s.starts_at, s.ends_at, s.sale_starts_at, s.sale_ends_at,
                               s.queue_enabled, v.name, v.address, v.city, v.lat, v.lng
                        FROM app.showtimes s JOIN app.venues v ON v.id = s.venue_id
                        WHERE s.event_id = :event ORDER BY s.starts_at, s.id
                        """,
                        new MapSqlParameterSource("event", event.id()),
                        (row, index) -> {
                            var venue =
                                    new PublicVenue(
                                                    row.getString("name"),
                                                    row.getString("address"),
                                                    row.getString("city"))
                                            .lat(row.getObject("lat", Double.class))
                                            .lng(row.getObject("lng", Double.class));
                            var opens = row.getObject("sale_starts_at", OffsetDateTime.class);
                            var closes = row.getObject("sale_ends_at", OffsetDateTime.class);
                            return new PublicShowtime(
                                    row.getObject("id", UUID.class),
                                    venue,
                                    row.getObject("starts_at", OffsetDateTime.class),
                                    row.getObject("ends_at", OffsetDateTime.class),
                                    opens,
                                    closes,
                                    status(now, opens, closes),
                                    row.getBoolean("queue_enabled"));
                        });
        var venue =
                showtimes.stream()
                        .filter(showtime -> !showtime.getStartsAt().isBefore(now))
                        .findFirst()
                        .or(() -> showtimes.stream().findFirst())
                        .map(PublicShowtime::getVenue)
                        .orElse(null);
        return new Detail(
                event.organizerId(),
                new PublicEventDetail(
                        event.slug(),
                        event.title(),
                        event.category(),
                        event.description(),
                        event.coverUrl(),
                        null,
                        venue,
                        showtimes));
    }

    static PublicSaleStatus status(
            OffsetDateTime now, OffsetDateTime opens, OffsetDateTime closes) {
        if (opens == null || !now.isBefore(closes)) {
            return PublicSaleStatus.SALE_ENDED;
        }
        return now.isBefore(opens) ? PublicSaleStatus.UPCOMING_SALE : PublicSaleStatus.ON_SALE;
    }

    private static CatalogException notFound() {
        return new CatalogException(HttpStatus.NOT_FOUND, "http_404", "Event not found.");
    }

    private static CatalogException badQuery() {
        return new CatalogException(HttpStatus.BAD_REQUEST, "http_400", "Invalid catalog query.");
    }

    public record Detail(UUID organizerId, PublicEventDetail event) {}

    private record EventInfo(
            UUID id,
            UUID organizerId,
            String slug,
            String title,
            String category,
            String description,
            String coverUrl) {}

    private record RankedCard(UUID id, PublicEventCard card, OffsetDateTime sortAt) {}

    private record Position(OffsetDateTime asOf, OffsetDateTime sortAt, String slug) {
        String encode() {
            var value = asOf + "\n" + sortAt + "\n" + slug;
            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(value.getBytes(StandardCharsets.UTF_8));
        }

        static Position decode(String value) {
            if (value.length() > 2048) {
                throw badQuery();
            }
            try {
                var parts =
                        new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8)
                                .split("\n", 3);
                return new Position(
                        OffsetDateTime.parse(parts[0]), OffsetDateTime.parse(parts[1]), parts[2]);
            } catch (IllegalArgumentException
                    | java.time.DateTimeException
                    | IndexOutOfBoundsException ex) {
                throw badQuery();
            }
        }
    }
}
