package vn.ticketbox.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meilisearch.sdk.Client;
import com.meilisearch.sdk.Config;
import com.meilisearch.sdk.Index;
import com.meilisearch.sdk.SearchRequest;
import com.meilisearch.sdk.exceptions.MeilisearchApiException;
import com.meilisearch.sdk.exceptions.MeilisearchException;
import com.meilisearch.sdk.model.SearchResultPaginated;
import com.meilisearch.sdk.model.Settings;
import com.meilisearch.sdk.model.SwapIndexesParams;
import com.meilisearch.sdk.model.TaskInfo;
import com.meilisearch.sdk.model.TaskStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.ticketbox.api.model.PublicEventCard;
import vn.ticketbox.api.model.PublicSaleStatus;
import vn.ticketbox.api.model.SearchEventPage;
import vn.ticketbox.platform.id.UuidV7;
import vn.ticketbox.platform.redis.RedisLeaseLock;

@Service
public class SearchIndexer {
    private static final String EVENTS = "events";
    private static final String REBUILD = "events_rebuild";
    private static final int BATCH_SIZE = 500;
    private final Client client;
    private final ObjectMapper json;
    private final NamedParameterJdbcTemplate jdbc;
    private final SearchOrganizerNames organizers;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final CatalogInventory catalogInventory;
    private final vn.ticketbox.catalog.internal.CoverStorage covers;
    private final RedisLeaseLock indexLock;

    SearchIndexer(
            vn.ticketbox.catalog.internal.CoverStorage covers,
            @Value("${ticketbox.search.url}") String url,
            @Value("${ticketbox.search.key}") String key,
            ObjectMapper json,
            NamedParameterJdbcTemplate jdbc,
            SearchOrganizerNames organizers,
            ApplicationEventPublisher events,
            Clock clock,
            CatalogInventory catalogInventory,
            RedisLeaseLock indexLock) {
        this.client = key.isBlank() ? null : new Client(new Config(url, key));
        this.json = json;
        this.jdbc = jdbc;
        this.covers = covers;
        this.organizers = organizers;
        this.events = events;
        this.clock = clock;
        this.catalogInventory = catalogInventory;
        this.indexLock = indexLock;
    }

    public boolean configured() {
        return client != null;
    }

    SearchEventPage search(
            String q,
            String category,
            String city,
            String price,
            String when,
            int page,
            int limit) {
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        var window = CatalogDateWindow.from(now, when);
        var filters = new ArrayList<String>();
        addEquality(filters, "category", category);
        addEquality(filters, "city", city);
        var priceFilter = PriceFilter.from(price);
        if (priceFilter != null) {
            filters.add(priceFilter.expression("minPrice"));
        }
        if (window != null) {
            filters.add(
                    "nextShowtimeAt >= "
                            + Math.max(
                                    now.toInstant().toEpochMilli(),
                                    window.start().toInstant().toEpochMilli()));
            filters.add("nextShowtimeAt < " + window.end().toInstant().toEpochMilli());
        }
        if (city != null && !city.isBlank() && window == null) {
            filters.add("nextShowtimeAt >= " + now.toInstant().toEpochMilli());
        }
        var request =
                new SearchRequest(q == null ? "" : VietnameseText.normalize(q))
                        .setPage(page)
                        .setHitsPerPage(limit)
                        .setFilter(filters.toArray(String[]::new))
                        .setSort(new String[] {"nextShowtimeAt:asc"});
        try {
            if (!configured()) {
                throw unavailable();
            }
            var result = (SearchResultPaginated) client.index(EVENTS).search(request);
            var cards = new java.util.LinkedHashMap<UUID, PublicEventCard>();
            result.getHits()
                    .forEach(
                            hit ->
                                    cards.put(
                                            UUID.fromString((String) hit.get("id")),
                                            card(hit, now)));
            catalogInventory.populateSoldOut(cards, now);
            return new SearchEventPage(List.copyOf(cards.values()), (long) result.getTotalHits());
        } catch (MeilisearchException ex) {
            throw unavailable();
        }
    }

    @Transactional
    public void requestReindex(UUID actor) {
        events.publishEvent(new SearchReindexRequested(UuidV7.next(), actor, clock.instant()));
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void onEventReviewed(EventReviewed event) {
        if (!"approve".equals(event.action())) {
            return;
        }
        withIndexLock(
                renew -> {
                    catalogInventory.refreshPrices(List.of(event.targetId()));
                    indexEvent(event.targetId(), renew);
                });
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void onCatalogPriceChanged(CatalogPriceChanged event) {
        if (configured()) {
            withIndexLock(renew -> indexEvent(event.eventId(), renew));
        }
    }

    private void indexEvent(UUID eventId, Runnable renew) {
        var documents = documents(eventId, null);
        if (!documents.isEmpty()) {
            var index = ensureIndex(EVENTS, false, renew);
            await(index, renew, () -> index.addDocuments(encode(documents), "id"));
        }
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void onSearchReindexRequested(SearchReindexRequested event) {
        withIndexLock(renew -> rebuild(ensureIndex(EVENTS, false, renew), renew));
    }

    public boolean healthy() {
        try {
            return configured() && Boolean.TRUE.equals(client.isHealthy());
        } catch (MeilisearchException ex) {
            return false;
        }
    }

    @Transactional(propagation = Propagation.NEVER)
    public void initialize(boolean dev) {
        withIndexLock(
                renew -> {
                    var index = ensureIndex(EVENTS, true, renew);
                    if (dev) {
                        rebuild(index, renew);
                    }
                });
    }

    private void withIndexLock(Consumer<Runnable> work) {
        if (!configured()) {
            throw unavailable();
        }
        indexLock.run("catalog-search", work);
    }

    private void rebuild(Index live, Runnable renew) {
        var staging = ensureIndex(REBUILD, true, renew);
        await(staging, renew, staging::deleteAllDocuments);
        UUID cursor = null;
        List<SearchDocument> batch;
        do {
            batch = documents(null, cursor);
            if (!batch.isEmpty()) {
                catalogInventory.refreshPrices(batch.stream().map(SearchDocument::id).toList());
                var refreshed = documents(null, cursor);
                await(staging, renew, () -> staging.addDocuments(encode(refreshed), "id"));
                batch = refreshed;
                cursor = refreshed.getLast().id();
            }
        } while (batch.size() == BATCH_SIZE);
        await(
                live,
                renew,
                () ->
                        client.swapIndexes(
                                new SwapIndexesParams[] {
                                    new SwapIndexesParams()
                                            .setIndexes(new String[] {EVENTS, REBUILD})
                                }));
        await(staging, renew, () -> client.deleteIndex(REBUILD));
    }

    private Index ensureIndex(String uid, boolean configure, Runnable renew) {
        try {
            client.getIndex(uid);
        } catch (MeilisearchApiException ex) {
            if (!"index_not_found".equals(ex.getCode())) {
                throw ex;
            }
            var index = client.index(uid);
            await(index, renew, () -> client.createIndex(uid, "id"));
            configure = true;
        }
        var index = client.index(uid);
        if (configure) {
            var settings =
                    new Settings()
                            .setSearchableAttributes(
                                    new String[] {
                                        "title", "searchText", "venueName", "organizerName"
                                    })
                            .setFilterableAttributes(
                                    new String[] {"category", "city", "nextShowtimeAt", "minPrice"})
                            .setSortableAttributes(new String[] {"nextShowtimeAt"});
            await(index, renew, () -> index.updateSettings(settings));
        }
        return index;
    }

    private void await(Index index, Runnable renew, Supplier<TaskInfo> submit) {
        renew.run();
        int uid = submit.get().getTaskUid();
        index.waitForTask(uid, 15_000, 100);
        if (client.getTask(uid).getStatus() != TaskStatus.SUCCEEDED) {
            throw new MeilisearchException("Meilisearch indexing task failed: " + uid);
        }
    }

    private List<SearchDocument> documents(UUID id, UUID after) {
        var rows =
                jdbc.query(
                        """
SELECT e.id, e.slug, e.title, e.category, e.cover_url, e.organizer_id, e.min_price,
       s.city, s.name, s.starts_at, s.sale_starts_at, s.sale_ends_at
FROM app.events e
LEFT JOIN LATERAL (
    SELECT v.city, v.name, st.starts_at, st.sale_starts_at, st.sale_ends_at
    FROM app.showtimes st JOIN app.venues v ON v.id = st.venue_id
    WHERE st.event_id = e.id AND st.starts_at >= :now
    ORDER BY st.starts_at, st.id LIMIT 1
) s ON TRUE
WHERE e.status = 'published'
  AND (CAST(:id AS uuid) IS NULL OR e.id = :id)
  AND (CAST(:after AS uuid) IS NULL OR e.id > :after)
ORDER BY e.id LIMIT :limit
""",
                        new MapSqlParameterSource("id", id)
                                .addValue("after", after)
                                .addValue("now", clock.instant().atOffset(ZoneOffset.UTC))
                                .addValue("limit", BATCH_SIZE),
                        (row, index) ->
                                new DocumentRow(
                                        row.getObject("id", UUID.class),
                                        row.getString("slug"),
                                        row.getString("title"),
                                        row.getString("category"),
                                        row.getString("city"),
                                        row.getString("name"),
                                        row.getObject("organizer_id", UUID.class),
                                        millis(row.getObject("starts_at", OffsetDateTime.class)),
                                        millis(
                                                row.getObject(
                                                        "sale_starts_at", OffsetDateTime.class)),
                                        millis(row.getObject("sale_ends_at", OffsetDateTime.class)),
                                        row.getString("cover_url"),
                                        row.getObject("min_price", Long.class)));
        var names =
                organizers.names(rows.stream().map(DocumentRow::organizerId).distinct().toList());
        return rows.stream().map(row -> row.document(names.get(row.organizerId()))).toList();
    }

    private void addEquality(List<String> filters, String field, String value) {
        if (value != null && !value.isBlank()) {
            filters.add(field + " = " + encode(value));
        }
    }

    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot encode search data", ex);
        }
    }

    private PublicEventCard card(Map<String, Object> hit, OffsetDateTime now) {
        var next = timestamp(hit, "nextShowtimeAt");
        var opens = timestamp(hit, "saleStartsAt");
        var closes = timestamp(hit, "saleEndsAt");
        var status = PublicCatalogService.status(now, opens, closes);
        boolean upcoming = next != null && !next.isBefore(now);
        var card =
                new PublicEventCard(
                                (String) hit.get("slug"),
                                (String) hit.get("title"),
                                (String) hit.get("category"),
                                upcoming ? (String) hit.get("city") : null,
                                covers.publicUrl((String) hit.get("coverUrl")),
                                upcoming ? next : null,
                                status)
                        .minPrice(
                                hit.get("minPrice") instanceof Number price
                                        ? price.longValue()
                                        : null);
        if (status == PublicSaleStatus.UPCOMING_SALE) {
            card.setSaleStartsAt(opens);
        }
        return card;
    }

    private static Long millis(OffsetDateTime date) {
        return date == null ? null : date.toInstant().toEpochMilli();
    }

    private static OffsetDateTime timestamp(Map<String, Object> hit, String field) {
        var value = (Number) hit.get(field);
        return value == null
                ? null
                : Instant.ofEpochMilli(value.longValue()).atOffset(ZoneOffset.UTC);
    }

    private static CatalogException unavailable() {
        return new CatalogException(
                HttpStatus.SERVICE_UNAVAILABLE, "search_unavailable", "Search is unavailable.");
    }

    private record DocumentRow(
            UUID id,
            String slug,
            String title,
            String category,
            String city,
            String venueName,
            UUID organizerId,
            Long nextShowtimeAt,
            Long saleStartsAt,
            Long saleEndsAt,
            String coverUrl,
            Long minPrice) {
        SearchDocument document(String organizerName) {
            String text =
                    String.join(
                            " ",
                            title,
                            blankIfNull(venueName),
                            blankIfNull(city),
                            blankIfNull(organizerName));
            return new SearchDocument(
                    id,
                    slug,
                    title,
                    category,
                    city,
                    venueName,
                    organizerName,
                    nextShowtimeAt,
                    saleStartsAt,
                    saleEndsAt,
                    coverUrl,
                    minPrice,
                    VietnameseText.normalize(text).strip());
        }

        private static String blankIfNull(String value) {
            return value == null ? "" : value;
        }
    }

    private record SearchDocument(
            UUID id,
            String slug,
            String title,
            String category,
            String city,
            String venueName,
            String organizerName,
            Long nextShowtimeAt,
            Long saleStartsAt,
            Long saleEndsAt,
            String coverUrl,
            Long minPrice,
            String searchText) {}
}
