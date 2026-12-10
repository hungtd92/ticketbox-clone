package vn.ticketbox.platform.observability;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.annotation.PreDestroy;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class InfoMetrics {
    // The Prometheus client reserves the _info suffix for native Info samples.
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final MultiGauge showtimes =
            MultiGauge.builder(MetricNames.SHOWTIME_INFO).register(registry);
    private final MultiGauge ticketTypes =
            MultiGauge.builder(MetricNames.TICKET_TYPE_INFO).register(registry);

    public void refreshShowtimes(List<? extends MultiGauge.Row<?>> rows) {
        showtimes.register(rows, true);
    }

    public void refreshTicketTypes(List<? extends MultiGauge.Row<?>> rows) {
        ticketTypes.register(rows, true);
    }

    public Collection<Gauge> gauges(String name) {
        return registry.find(name).gauges();
    }

    @PreDestroy
    public void close() {
        registry.close();
    }
}
