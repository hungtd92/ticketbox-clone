package vn.ticketbox.platform.observability;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.config.MeterFilter;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class MetricLabelPrivacy {
    private static final Set<String> FORBIDDEN =
            Set.of(
                    "userid",
                    "email",
                    "ip",
                    "orderid",
                    "holdid",
                    "queueid",
                    "scanid",
                    "ticketid",
                    "token");
    private static final Set<String> IDENTIFIERS = Set.of("showtime", "ticket_type");
    private static final Pattern UUID =
            Pattern.compile("(?i)[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    private static final Pattern EMAIL_OR_IPV4 =
            Pattern.compile("[^\\s@]+@[^\\s@]+|(?<![\\d.])(?:\\d{1,3}\\.){3}\\d{1,3}(?![\\d.])");
    private static final Pattern IPV6 =
            Pattern.compile(
                    "(?i)(?<![0-9a-z:])"
                            + "(?:(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}"
                            + "|(?:[0-9a-f]{1,4}:)*[0-9a-f]{0,4}::"
                            + "(?:[0-9a-f]{1,4}:)*[0-9a-f]{0,4})(?![0-9a-z:])");

    public static String scrub(String value) {
        return UUID.matcher(scrubContact(value)).replaceAll("[redacted]");
    }

    private static String scrubContact(String value) {
        return IPV6.matcher(EMAIL_OR_IPV4.matcher(value).replaceAll("[redacted]"))
                .replaceAll("[redacted]");
    }

    @Bean
    MeterFilter privateMetricLabels() {
        return new MeterFilter() {
            @Override
            public Meter.Id map(Meter.Id id) {
                return id.replaceTags(
                        id.getTags().stream()
                                .filter(
                                        tag ->
                                                !FORBIDDEN.contains(
                                                        tag.getKey()
                                                                .replace("_", "")
                                                                .toLowerCase(Locale.ROOT)))
                                .map(
                                        tag ->
                                                Tag.of(
                                                        tag.getKey(),
                                                        IDENTIFIERS.contains(tag.getKey())
                                                                ? scrubContact(tag.getValue())
                                                                : scrub(tag.getValue())))
                                .toList());
            }
        };
    }
}
