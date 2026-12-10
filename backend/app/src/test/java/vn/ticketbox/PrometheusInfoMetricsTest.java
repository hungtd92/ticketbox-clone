package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;
import vn.ticketbox.platform.observability.InfoMetrics;

class PrometheusInfoMetricsTest {
    @Test
    void exportsInfoSuffixLabelsAndValueWithPrometheusTextFormat() {
        var prometheus = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        var metrics = new InfoMetrics();
        try {
            new PrometheusInfoMetrics().ticketboxInfoCollectors(metrics).customize(prometheus);
            String showtime = "00000000-0000-7000-8000-000000000001";
            String ticketType = "00000000-0000-7000-8000-000000000002";
            metrics.refreshShowtimes(
                    List.of(
                            MultiGauge.Row.of(
                                    Tags.of(
                                            "showtime",
                                            showtime,
                                            "event_title",
                                            "Đêm nhạc",
                                            "starts_at",
                                            "2026-12-10T00:00:00Z"),
                                    1)));
            metrics.refreshTicketTypes(
                    List.of(
                            MultiGauge.Row.of(
                                    Tags.of(
                                            "showtime",
                                            showtime,
                                            "ticket_type",
                                            ticketType,
                                            "name",
                                            "Standard"),
                                    1)));
            assertThat(prometheus.scrape())
                    .contains(
                            "ticketbox_showtime_info{event_title=\"Đêm nhạc\",showtime=\""
                                    + showtime
                                    + "\",starts_at=\"2026-12-10T00:00:00Z\"} 1")
                    .contains(
                            "ticketbox_ticket_type_info{name=\"Standard\",showtime=\""
                                    + showtime
                                    + "\",ticket_type=\""
                                    + ticketType
                                    + "\"} 1");
            metrics.refreshShowtimes(List.of());
            metrics.refreshTicketTypes(List.of());
            assertThat(prometheus.scrape())
                    .doesNotContain("ticketbox_showtime_info{", "ticketbox_ticket_type_info{");
        } finally {
            prometheus.close();
            metrics.close();
        }
    }
}
