package vn.ticketbox.catalog;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.modulith.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ticketbox.inventory.v1.GetAvailabilitySummaryRequest;
import ticketbox.inventory.v1.ShowtimeAvailabilitySummary;
import vn.ticketbox.api.model.PublicEventCard;
import vn.ticketbox.inventory.api.InventoryEvents.TicketTypesChanged;
import vn.ticketbox.inventory.api.InventoryPort;

@Service
class CatalogInventory {
    private final NamedParameterJdbcTemplate jdbc;
    private final InventoryPort inventoryPort;
    private final ApplicationEventPublisher events;

    CatalogInventory(
            NamedParameterJdbcTemplate jdbc,
            InventoryPort inventoryPort,
            ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.inventoryPort = inventoryPort;
        this.events = events;
    }

    @ApplicationModuleListener
    public void onTicketTypesChanged(TicketTypesChanged event) {
        var sql = jdbc.getJdbcTemplate();
        if (sql.update(
                        "INSERT INTO app.ticket_price_events VALUES (?) ON CONFLICT DO NOTHING",
                        event.eventId())
                == 0) {
            return;
        }
        var owners =
                sql.query(
                        "SELECT event_id FROM app.showtimes WHERE id = ?",
                        (row, index) -> row.getObject(1, UUID.class),
                        event.showtimeId());
        if (owners.isEmpty()) {
            return;
        }
        UUID eventId = owners.getFirst();
        refreshPrices(List.of(eventId));
        events.publishEvent(new CatalogPriceChanged(eventId));
    }

    @Transactional
    void refreshPrices(List<UUID> ids) {
        if (ids.isEmpty()) {
            return;
        }
        jdbc.queryForList(
                "SELECT id FROM app.events WHERE id IN (:ids) ORDER BY id FOR UPDATE",
                Map.of("ids", ids),
                UUID.class);
        var showtimes = showtimes(ids, null);
        var availability = availability(showtimes);
        for (var id : ids) {
            var minPrice =
                    showtimes.stream()
                            .filter(showtime -> showtime.eventId().equals(id))
                            .map(showtime -> availability.get(showtime.id()))
                            .filter(java.util.Objects::nonNull)
                            .filter(ShowtimeAvailabilitySummary::hasMinPrice)
                            .mapToLong(ShowtimeAvailabilitySummary::getMinPrice)
                            .min();
            jdbc.getJdbcTemplate()
                    .update(
                            "UPDATE app.events SET min_price = ? WHERE id = ?",
                            minPrice.isPresent() ? minPrice.getAsLong() : null,
                            id);
        }
    }

    void populateSoldOut(Map<UUID, PublicEventCard> cards, OffsetDateTime now) {
        var showtimes = showtimes(List.copyOf(cards.keySet()), now);
        var availability = availability(showtimes);
        var byEvent = showtimes.stream().collect(Collectors.groupingBy(Showtime::eventId));
        cards.forEach(
                (id, card) -> {
                    var upcoming = byEvent.getOrDefault(id, List.of());
                    card.setSoldOut(
                            !upcoming.isEmpty()
                                    && upcoming.stream()
                                            .allMatch(
                                                    showtime -> {
                                                        var summary =
                                                                availability.get(showtime.id());
                                                        return summary != null
                                                                && summary.getRemainingTotal() == 0;
                                                    }));
                });
    }

    private List<Showtime> showtimes(List<UUID> ids, OffsetDateTime now) {
        if (ids.isEmpty()) {
            return List.of();
        }
        var params = new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("ids", ids);
        if (now != null) {
            params.addValue("now", now);
        }
        return jdbc.query(
                "SELECT id, event_id FROM app.showtimes WHERE event_id IN (:ids)"
                        + (now == null ? "" : " AND starts_at >= :now"),
                params,
                (row, index) ->
                        new Showtime(
                                row.getObject("id", UUID.class).toString(),
                                row.getObject("event_id", UUID.class)));
    }

    private Map<String, ShowtimeAvailabilitySummary> availability(List<Showtime> showtimes) {
        if (showtimes.isEmpty()) {
            return Map.of();
        }
        return inventoryPort
                .getAvailabilitySummary(
                        GetAvailabilitySummaryRequest.newBuilder()
                                .addAllShowtimeId(showtimes.stream().map(Showtime::id).toList())
                                .build())
                .getItemsList()
                .stream()
                .collect(
                        Collectors.toMap(ShowtimeAvailabilitySummary::getShowtimeId, item -> item));
    }

    private record Showtime(String id, UUID eventId) {}
}
