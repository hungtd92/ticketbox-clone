package vn.ticketbox.checkin.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class CheckinServiceTest {
    @Test
    void winnerGuardBreaksTiesByScanId() {
        assertTrue(
                CheckinService.WINNER_UPDATE.contains(
                        "used_at = CAST(? AS timestamptz) AND used_scan_id > ?"));
    }

    @Test
    void futureScanIsClampedOnlyBeyondTwoMinutes() {
        var received = Instant.parse("2026-12-09T08:00:00Z");
        assertEquals(
                received.plusSeconds(120),
                CheckinService.effectiveTime(received.plusSeconds(120), received));
        assertEquals(
                received,
                CheckinService.effectiveTime(received.plusSeconds(120).plusNanos(1), received));
    }
}
