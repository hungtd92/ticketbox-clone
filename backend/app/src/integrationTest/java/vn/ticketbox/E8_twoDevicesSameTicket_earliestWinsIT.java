package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static ticketbox.checkin.v1.ScanOutcome.*;

import org.junit.jupiter.api.Test;

class E8_twoDevicesSameTicket_earliestWinsIT extends CheckinIntegrationFixture {
    @Test
    void earliestScanWinsWhenItsDeviceSyncsSecond() {
        var late = scan(qr, showtime, now);
        var early = scan(qr, showtime, now.minusSeconds(30));
        var original = submit("East", late);
        assertThat(original.getOutcome()).isEqualTo(SCAN_OUTCOME_ACCEPTED);
        assertThat(submit("West", early).getOutcome()).isEqualTo(SCAN_OUTCOME_ACCEPTED);
        assertThat(winner()).isEqualTo(early.getScanId());
        assertThat(submit("East", late)).isEqualTo(original);
        var duplicate = submit("East", scan(qr, showtime, now));
        assertThat(duplicate.getOutcome()).isEqualTo(SCAN_OUTCOME_ALREADY_USED);
        assertThat(duplicate.getFirstGate()).isEqualTo("West");
        assertThat(duplicate.getFirstScannedAt()).isEqualTo(early.getScannedAt());
        assertThat(
                        jdbc.queryForObject(
                                """
                                SELECT count(*) FROM checkin.scans WHERE ticket_id = ?
                                  AND outcome = 'accepted' AND NOT superseded
                                """,
                                Integer.class,
                                ticket))
                .isEqualTo(1);
    }
}
