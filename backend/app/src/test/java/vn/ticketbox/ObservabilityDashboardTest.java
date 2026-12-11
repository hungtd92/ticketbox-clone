package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import vn.ticketbox.platform.observability.MetricNames;

class ObservabilityDashboardTest {
    private static final Pattern QUOTED = Pattern.compile("\"(?:\\\\.|[^\"\\\\])*\"");
    private static final Pattern LABELS_OR_RANGES = Pattern.compile("\\{[^}]*}|\\[[^]]*]");
    private static final Pattern GROUP =
            Pattern.compile("\\b(?:by|without|on|ignoring|group_left|group_right)\\s*\\([^)]*\\)");
    private static final Pattern METRIC =
            Pattern.compile("\\b[a-zA-Z_][a-zA-Z_0-9]*\\b(?!\\s*\\(|\\w)");

    @Test
    void dashboardPromqlUsesKnownMetricNamesAndEveryPanelHasDatasource() throws Exception {
        var names =
                new HashSet<>(
                        Set.of(
                                "http_server_requests_seconds_count",
                                "http_server_requests_seconds_bucket",
                                "hikaricp_connections_active",
                                "hikaricp_connections_pending",
                                "jvm_memory_used_bytes",
                                "jvm_memory_committed_bytes",
                                "jobrunr_jobs_by_state",
                                "lettuce_command_completion_seconds_bucket",
                                "lettuce_command_completion_seconds_max",
                                "jvm_gc_pause_seconds_bucket",
                                "jvm_gc_pause_seconds_max",
                                "process_cpu_usage",
                                "system_cpu_usage",
                                "ticketbox_task_duration_seconds_bucket",
                                "ticketbox_task_duration_seconds_max"));
        for (var field : MetricNames.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                names.add((String) field.get(null));
            }
        }

        var path = Path.of("../../infra/grafana/dashboards/ticketbox.json");
        var dashboard = new ObjectMapper().readTree(path.toFile());
        var found = new HashSet<String>();
        for (var panel : dashboard.path("panels")) {
            var uid = panel.at("/datasource/uid").asText();
            assertThat(uid).isIn("prometheus", "loki");
            if (panel.path("type").asText().equals("row")) continue;
            assertThat(panel.path("description").asText()).isNotBlank();
            assertThat(panel.at("/fieldConfig/defaults/unit").asText()).isNotBlank();
            for (var target : panel.path("targets")) {
                assertThat(target.at("/datasource/uid").asText()).isEqualTo(uid);
                if (uid.equals("prometheus")) {
                    checkExpression(target.path("expr").asText(), names, found);
                }
            }
        }
        checkExpression(dashboard.at("/templating/list/0/query").asText(), names, found);
        assertThat(found)
                .contains(
                        MetricNames.INVENTORY_AVAILABLE,
                        MetricNames.SHOWTIME_INFO,
                        MetricNames.QUEUE_WAITING,
                        "http_server_requests_seconds_count",
                        "lettuce_command_completion_seconds_bucket",
                        "lettuce_command_completion_seconds_max",
                        "jvm_gc_pause_seconds_bucket",
                        "jvm_gc_pause_seconds_max",
                        "process_cpu_usage",
                        "system_cpu_usage",
                        "ticketbox_task_duration_seconds_bucket",
                        "ticketbox_task_duration_seconds_max");
    }

    private static void checkExpression(String expression, Set<String> names, Set<String> found) {
        String tokens = QUOTED.matcher(expression).replaceAll("");
        tokens = LABELS_OR_RANGES.matcher(tokens).replaceAll("");
        tokens = GROUP.matcher(tokens).replaceAll("").replaceAll("\\bor\\b", "");
        var matches = METRIC.matcher(tokens);
        while (matches.find()) {
            String metric = matches.group();
            assertThat(names).as("metric in %s", expression).contains(metric);
            found.add(metric);
        }
    }
}
