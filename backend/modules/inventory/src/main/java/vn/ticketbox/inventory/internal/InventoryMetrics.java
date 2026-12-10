package vn.ticketbox.inventory.internal;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import vn.ticketbox.inventory.api.InventoryEvents.ReleaseReason;
import vn.ticketbox.platform.observability.InfoMetrics;
import vn.ticketbox.platform.observability.MetricNames;

@Component
class InventoryMetrics {
    private final Counter expired;
    private final Counter cancelled;
    private final Counter corrections;
    private final MeterRegistry registry;
    private final MultiGauge availability;
    private final InfoMetrics info;

    InventoryMetrics(ObjectProvider<MeterRegistry> registries, ObjectProvider<InfoMetrics> info) {
        registry = registries.getIfAvailable(SimpleMeterRegistry::new);
        availability = MultiGauge.builder(MetricNames.INVENTORY_AVAILABLE).register(registry);
        this.info = info.getIfAvailable(InfoMetrics::new);
        expired = registry.counter("holds.released", "reason", ReleaseReason.expired.name());
        cancelled = registry.counter("holds.released", "reason", ReleaseReason.cancelled.name());
        corrections = registry.counter("inventory.reconcile.corrections");
    }

    void holdReleased(ReleaseReason reason) {
        registry.counter(MetricNames.HOLDS_RELEASED, "reason", reason.name()).increment();
        (reason == ReleaseReason.expired ? expired : cancelled).increment();
    }

    void refreshAvailability(List<MultiGauge.Row<?>> quantities, List<MultiGauge.Row<?>> names) {
        availability.register(quantities, true);
        info.refreshTicketTypes(names);
    }

    void hold(String outcome) {
        registry.counter(MetricNames.HOLDS, "outcome", outcome).increment();
    }

    void confirmed() {
        registry.counter(MetricNames.HOLDS_RELEASED, "reason", "confirmed").increment();
    }

    void corrected() {
        corrections.increment();
        registry.counter(MetricNames.INVENTORY_CORRECTIONS).increment();
    }
}
