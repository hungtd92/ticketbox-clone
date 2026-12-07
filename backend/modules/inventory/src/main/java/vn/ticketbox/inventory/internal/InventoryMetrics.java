package vn.ticketbox.inventory.internal;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import vn.ticketbox.inventory.api.InventoryEvents.ReleaseReason;

@Component
class InventoryMetrics {
    private final Counter expired;
    private final Counter cancelled;
    private final Counter corrections;

    InventoryMetrics(ObjectProvider<MeterRegistry> registries) {
        var registry = registries.getIfAvailable(SimpleMeterRegistry::new);
        expired = registry.counter("holds.released", "reason", ReleaseReason.expired.name());
        cancelled = registry.counter("holds.released", "reason", ReleaseReason.cancelled.name());
        corrections = registry.counter("inventory.reconcile.corrections");
    }

    void holdReleased(ReleaseReason reason) {
        (reason == ReleaseReason.expired ? expired : cancelled).increment();
    }

    void corrected() {
        corrections.increment();
    }
}
