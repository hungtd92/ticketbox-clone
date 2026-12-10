package vn.ticketbox.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MetricLabelPrivacyTest {
    @Test
    void retainsOnlyPermittedLabelsAndIdentifiers() {
        var registry = new SimpleMeterRegistry();
        try {
            registry.config().meterFilter(new MetricLabelPrivacy().privateMetricLabels());
            String showtime = UUID.randomUUID().toString();
            String type = UUID.randomUUID().toString();
            var meter =
                    registry.counter(
                            MetricNames.HOLDS,
                            "outcome",
                            "created",
                            "showtime",
                            showtime,
                            "ticket_type",
                            type,
                            "userId",
                            showtime,
                            "email",
                            "buyer@example.com",
                            "ip",
                            "192.0.2.1",
                            "orderId",
                            showtime,
                            "holdId",
                            showtime,
                            "queueId",
                            showtime,
                            "scanId",
                            showtime,
                            "ticketId",
                            showtime,
                            "token",
                            "secret",
                            "label",
                            showtime + " buyer@example.com 192.0.2.1 ::1 2001:db8::4");
            meter.increment();
            assertThat(registry.get("ticketbox_holds_total").counter().count()).isEqualTo(1);
            var tags = meter.getId();
            assertThat(tags.getTags()).hasSize(4);
            assertThat(tags.getTag("showtime")).isEqualTo(showtime);
            assertThat(tags.getTag("ticket_type")).isEqualTo(type);
            assertThat(tags.getTag("outcome")).isEqualTo("created");
            assertThat(tags.getTag("label"))
                    .isEqualTo("[redacted] [redacted] [redacted] [redacted] [redacted]");
            assertThat(MetricLabelPrivacy.scrub("Đêm nhạc · 2026-12-10T12:00:00Z"))
                    .isEqualTo("Đêm nhạc · 2026-12-10T12:00:00Z");
        } finally {
            registry.close();
        }
    }
}
