package vn.ticketbox.catalog;

import java.time.DayOfWeek;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import org.springframework.http.HttpStatus;

record CatalogDateWindow(OffsetDateTime start, OffsetDateTime end) {
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    static CatalogDateWindow from(OffsetDateTime now, String when) {
        var date = now.atZoneSameInstant(VIETNAM).toLocalDate();
        return switch (when) {
            case "all" -> null;
            case "weekend" -> {
                var saturday =
                        date.getDayOfWeek() == DayOfWeek.SUNDAY
                                ? date.minusDays(1)
                                : date.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
                yield new CatalogDateWindow(
                        saturday.atStartOfDay(VIETNAM).toOffsetDateTime(),
                        saturday.plusDays(2).atStartOfDay(VIETNAM).toOffsetDateTime());
            }
            case "month" ->
                    new CatalogDateWindow(
                            date.withDayOfMonth(1).atStartOfDay(VIETNAM).toOffsetDateTime(),
                            date.withDayOfMonth(1)
                                    .plusMonths(1)
                                    .atStartOfDay(VIETNAM)
                                    .toOffsetDateTime());
            default ->
                    throw new CatalogException(
                            HttpStatus.BAD_REQUEST, "http_400", "Invalid catalog query.");
        };
    }
}
