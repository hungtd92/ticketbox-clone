package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static ticketbox.checkin.v1.ScanOutcome.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import ticketbox.checkin.v1.Scan;
import ticketbox.checkin.v1.ScanResult;

class CheckinIT extends CheckinIntegrationFixture {
    @Test
    void fiftyConcurrentScansUseEarliestTimeAndUnsignedUuidTieBreak() throws Exception {
        var random = new Random(31);
        var scans = new ArrayList<Scan>();
        for (int i = 0; i < 48; i++) {
            scans.add(scan(qr, showtime, now.minusSeconds(random.nextInt(8))));
        }
        var time = now.minusSeconds(20);
        var first =
                scan(qr, showtime, time).toBuilder()
                        .setScanId("7fffffff-ffff-4fff-8fff-ffffffffffff")
                        .build();
        var second =
                scan(qr, showtime, time).toBuilder()
                        .setScanId("80000000-0000-4000-8000-000000000000")
                        .build();
        scans.addAll(List.of(second, first));

        var ready = new CountDownLatch(scans.size());
        var start = new CountDownLatch(1);
        var results = new ArrayList<Future<ScanResult>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var scan : scans) {
                results.add(
                        executor.submit(
                                () -> {
                                    ready.countDown();
                                    if (!start.await(10, TimeUnit.SECONDS)) {
                                        throw new AssertionError("Concurrent scans did not start");
                                    }
                                    return submit(scan.getScanId(), scan);
                                }));
            }
            try {
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            for (int i = 0; i < scans.size(); i++) {
                assertThat(submit("replay", scans.get(i)))
                        .isEqualTo(results.get(i).get(15, TimeUnit.SECONDS));
            }
        }
        assertThat(winner()).isEqualTo(first.getScanId());
    }

    @Test
    void validatesShowtimeTicketVersionAndFutureTime() {
        assertThat(submit("East", scan(qr, UUID.randomUUID(), now)).getOutcome())
                .isEqualTo(SCAN_OUTCOME_WRONG_SHOWTIME);
        var unknown = signer.issue(UUID.randomUUID(), showtime, 1, now);
        assertThat(submit("East", scan(unknown, showtime, now)).getOutcome())
                .isEqualTo(SCAN_OUTCOME_UNKNOWN_TICKET);
        var wrongVersion = signer.issue(ticket, showtime, 2, now);
        assertThat(submit("East", scan(wrongVersion, showtime, now)).getOutcome())
                .isEqualTo(SCAN_OUTCOME_REVOKED);
        var future = scan(qr, showtime, now.plusSeconds(300));
        assertThat(submit("East", future).getOutcome()).isEqualTo(SCAN_OUTCOME_ACCEPTED);
        assertThat(
                        jdbc.queryForObject(
                                """
SELECT scanned_at = received_at FROM checkin.scans WHERE scan_id = ?
""",
                                Boolean.class,
                                UUID.fromString(future.getScanId())))
                .isTrue();
    }
}
