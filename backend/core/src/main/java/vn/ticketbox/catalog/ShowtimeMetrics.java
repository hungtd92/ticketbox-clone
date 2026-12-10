package vn.ticketbox.catalog;

import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.ticketbox.platform.observability.InfoMetrics;
import vn.ticketbox.platform.observability.MetricLabelPrivacy;

@Component
class ShowtimeMetrics {
    private final JdbcTemplate jdbc;
    private final InfoMetrics metrics;

    ShowtimeMetrics(JdbcTemplate jdbc, InfoMetrics metrics) {
        this.jdbc = jdbc;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelay = 15000)
    void refresh() {
        var rows =
                jdbc.query(
                        """
                        SELECT s.id, e.title, s.starts_at FROM app.showtimes s
                        JOIN app.events e ON e.id = s.event_id
                        WHERE e.status = 'published' AND s.sale_ends_at > CURRENT_TIMESTAMP
                        """,
                        (row, index) ->
                                MultiGauge.Row.of(
                                        Tags.of(
                                                "showtime", row.getString("id"),
                                                "event_title",
                                                        MetricLabelPrivacy.scrub(
                                                                row.getString("title")),
                                                "starts_at",
                                                        row.getObject(
                                                                        "starts_at",
                                                                        OffsetDateTime.class)
                                                                .toInstant()
                                                                .toString()),
                                        1));
        metrics.refreshShowtimes(rows);
    }
}
