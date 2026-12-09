package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static ticketbox.checkin.v1.ScanOutcome.SCAN_OUTCOME_ACCEPTED;
import static ticketbox.checkin.v1.ScanOutcome.SCAN_OUTCOME_ALREADY_USED;

import com.google.protobuf.Timestamp;
import com.zaxxer.hikari.HikariDataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import ticketbox.checkin.v1.GetManifestRequest;
import ticketbox.inventory.v1.CreateTicketTypeRequest;
import ticketbox.inventory.v1.HoldItem;
import ticketbox.inventory.v1.HoldRequest;
import ticketbox.inventory.v1.SetShowtimesBookableRequest;
import ticketbox.inventory.v1.TicketTypeSettings;
import vn.ticketbox.catalog.TicketShowtimes;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.inventory.internal.InventoryJobs;

@TestPropertySource(properties = "spring.datasource.hikari.maximum-pool-size=10")
class JdbcPoolIT extends CheckinIntegrationFixture {
    @Autowired private HikariDataSource pool;
    @Autowired private InventoryPort inventory;
    @Autowired private InventoryJobs jobs;
    @Autowired private TicketShowtimes showtimes;

    @Test
    void ticketShowtimeReadsReturnTheirConnection() {
        // Even an empty result for a nonempty input must close the JDBC result set.
        for (int i = 0; i < 12; i++) {
            assertThat(showtimes.find(List.of(showtime))).isEmpty();
        }
        assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();
    }

    @Test
    void inventoryJobsAndOneHundredRequestsShareTenConnections() throws Exception {
        inventory.setShowtimesBookable(
                SetShowtimesBookableRequest.newBuilder()
                        .addShowtimeId(showtime.toString())
                        .build());
        var saleStarts = Timestamp.newBuilder().setSeconds(now.minusSeconds(60).getEpochSecond());
        var saleEnds = Timestamp.newBuilder().setSeconds(now.plusSeconds(600).getEpochSecond());
        String type =
                inventory
                        .createTicketType(
                                CreateTicketTypeRequest.newBuilder()
                                        .setRequestId(UUID.randomUUID().toString())
                                        .setShowtimeId(showtime.toString())
                                        .setSettings(
                                                TicketTypeSettings.newBuilder()
                                                        .setName("General")
                                                        .setPrice(100_000)
                                                        .setTotalQty(50)
                                                        .setMaxPerOrder(1)
                                                        .setSaleStartsAt(saleStarts)
                                                        .setSaleEndsAt(saleEnds))
                                        .build())
                        .getItem()
                        .getId();
        UUID expired = UUID.fromString(inventory.hold(hold(type)).getHoldId());
        jdbc.update("UPDATE inventory.holds SET expires_at = now() WHERE id = ?", expired);

        var tasks = new ArrayList<Runnable>();
        tasks.add(jobs::sweepExpiredHolds);
        tasks.add(jobs::reconcile);
        var manifest = GetManifestRequest.newBuilder().setShowtimeId(showtime.toString()).build();
        for (int i = 0; i < 34; i++) {
            tasks.add(() -> assertThat(inventory.hold(hold(type)).getHoldId()).isNotBlank());
        }
        for (int i = 0; i < 33; i++) {
            tasks.add(
                    () -> assertThat(checkin.getManifest(manifest).getTicketsCount()).isEqualTo(1));
            tasks.add(
                    () ->
                            assertThat(submit("East", scan(qr, showtime, now)).getOutcome())
                                    .isIn(SCAN_OUTCOME_ACCEPTED, SCAN_OUTCOME_ALREADY_USED));
        }

        var ready = new CountDownLatch(tasks.size());
        var start = new CountDownLatch(1);
        var results = new ArrayList<Future<Void>>();
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Runnable task : tasks) {
                results.add(
                        workers.submit(
                                () -> {
                                    ready.countDown();
                                    assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                                    task.run();
                                    return null;
                                }));
            }
            try {
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            for (var result : results) {
                result.get(20, TimeUnit.SECONDS);
            }
        }

        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM inventory.holds WHERE id = ?",
                                String.class,
                                expired))
                .isEqualTo("released");
        await().untilAsserted(
                        () ->
                                assertThat(pool.getHikariPoolMXBean().getActiveConnections())
                                        .isZero());
    }

    private HoldRequest hold(String type) {
        return HoldRequest.newBuilder()
                .setRequestId(UUID.randomUUID().toString())
                .setUserId(UUID.randomUUID().toString())
                .setShowtimeId(showtime.toString())
                .addItems(HoldItem.newBuilder().setTicketTypeId(type).setQty(1))
                .build();
    }
}
