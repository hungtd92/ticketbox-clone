package vn.ticketbox.inventory.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import vn.ticketbox.inventory.api.InventoryEvents.ReleaseReason;
import vn.ticketbox.platform.observability.InfoMetrics;

class InventoryMetricsTest {
    @Test
    void recordsHoldOutcomesAndReplacesTheStockSnapshot() {
        var registry = new SimpleMeterRegistry();
        var info = new InfoMetrics();
        try {
            var beans = new DefaultListableBeanFactory();
            beans.registerSingleton("metrics", registry);
            beans.registerSingleton("info", info);
            var metrics =
                    new InventoryMetrics(
                            beans.getBeanProvider(MeterRegistry.class),
                            beans.getBeanProvider(InfoMetrics.class));
            metrics.hold("created");
            metrics.hold("sold_out");
            metrics.holdReleased(ReleaseReason.expired);
            metrics.confirmed();

            assertEquals(
                    1.0,
                    registry.get("ticketbox_holds_total")
                            .tag("outcome", "created")
                            .counter()
                            .count());
            assertEquals(
                    1.0,
                    registry.get("ticketbox_holds_total")
                            .tag("outcome", "sold_out")
                            .counter()
                            .count());
            assertEquals(
                    1.0,
                    registry.get("ticketbox_holds_released_total")
                            .tag("reason", "expired")
                            .counter()
                            .count());
            assertEquals(
                    1.0,
                    registry.get("ticketbox_holds_released_total")
                            .tag("reason", "confirmed")
                            .counter()
                            .count());

            var tags =
                    Tags.of(
                            "showtime",
                            UUID.randomUUID().toString(),
                            "ticket_type",
                            UUID.randomUUID().toString());
            var stock = "ticketbox_inventory_available";
            var ticketType = "ticketbox_ticket_type_info";
            var names =
                    List.<MultiGauge.Row<?>>of(MultiGauge.Row.of(tags.and("name", "Standard"), 1));
            metrics.refreshAvailability(List.of(MultiGauge.Row.of(tags, 4)), names);
            assertEquals(4.0, registry.get(stock).tags(tags).gauge().value());
            var typeGauge = info.gauges(ticketType).iterator().next();
            assertEquals(1.0, typeGauge.value());
            assertEquals("Standard", typeGauge.getId().getTag("name"));

            metrics.refreshAvailability(List.of(MultiGauge.Row.of(tags, 0)), names);
            assertEquals(0.0, registry.get(stock).tags(tags).gauge().value());
            metrics.refreshAvailability(List.of(), List.of());
            assertNull(registry.find(stock).gauge());
            assertEquals(0, info.gauges(ticketType).size());
        } finally {
            registry.close();
            info.close();
        }
    }
}
