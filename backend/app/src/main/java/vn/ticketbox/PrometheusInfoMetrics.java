package vn.ticketbox;

import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import io.prometheus.metrics.model.registry.Collector;
import io.prometheus.metrics.model.snapshots.InfoSnapshot;
import io.prometheus.metrics.model.snapshots.Labels;
import io.prometheus.metrics.model.snapshots.MetricMetadata;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vn.ticketbox.platform.observability.InfoMetrics;
import vn.ticketbox.platform.observability.MetricNames;

@Configuration(proxyBeanMethods = false)
class PrometheusInfoMetrics {
    @Bean
    MeterRegistryCustomizer<PrometheusMeterRegistry> ticketboxInfoCollectors(InfoMetrics metrics) {
        return registry -> {
            register(registry, metrics, MetricNames.SHOWTIME_INFO);
            register(registry, metrics, MetricNames.TICKET_TYPE_INFO);
        };
    }

    private static void register(
            PrometheusMeterRegistry registry, InfoMetrics metrics, String name) {
        String baseName = name.substring(0, name.length() - "_info".length());
        registry.getPrometheusRegistry()
                .register(
                        new Collector() {
                            @Override
                            public String getPrometheusName() {
                                return baseName;
                            }

                            @Override
                            public InfoSnapshot collect() {
                                var values =
                                        metrics.gauges(name).stream()
                                                .map(
                                                        gauge -> {
                                                            var labels = Labels.builder();
                                                            gauge.getId()
                                                                    .getTags()
                                                                    .forEach(
                                                                            tag ->
                                                                                    labels.label(
                                                                                            tag
                                                                                                    .getKey(),
                                                                                            tag
                                                                                                    .getValue()));
                                                            return new InfoSnapshot
                                                                    .InfoDataPointSnapshot(
                                                                    labels.build());
                                                        })
                                                .toList();
                                return new InfoSnapshot(new MetricMetadata(baseName), values);
                            }
                        });
    }
}
