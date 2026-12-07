package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import vn.ticketbox.inventory.api.SoldOutException;
import vn.ticketbox.inventory.internal.InventoryJobs;

@Import(HoldExpiryIT.Observability.class)
@TestPropertySource(
        properties = {
            "ticketbox.hold-ttl=3m",
            "jobrunr.job-scheduler.enabled=true",
            "jobrunr.background-job-server.enabled=false"
        })
class InventoryReconcileIT extends InventoryIntegrationSupport {
    private static final Duration HOLD_TTL = Duration.ofMinutes(3);
    private static final Clock CLOCK = Clock.fixed(Clock.systemUTC().instant(), ZoneOffset.UTC);

    @TestBean(name = "inventoryClock", methodName = "fixedClock")
    Clock clock;

    @Autowired InventoryJobs jobs;
    @Autowired SimpleMeterRegistry metrics;

    static Clock fixedClock() {
        return CLOCK;
    }

    @AfterEach
    void removeFixtures() {
        jdbc.update("delete from inventory.holds where showtime_id = ?", showtime);
        jdbc.update("delete from inventory.ticket_types where showtime_id = ?", showtime);
        jdbc.update("delete from inventory.bookable_showtimes where showtime_id = ?", showtime);
    }

    @Test
    void E2_repairsPersistentHighAndLowCountersAndRecreatesMissingKey() {
        var high = ticket(10, 1);
        var low = ticket(10, 1);
        var missing = ticket(10, 1);
        var exact = ticket(10, 1);
        var changes = corrections();
        set(high, "12");
        set(low, "2");
        set(exact, "10");
        redis.delete(redisKey(missing));

        jobs.reconcile();
        assertThat(cached(high)).isEqualTo("12");
        assertThat(cached(low)).isEqualTo("2");
        assertThat(cached(missing)).isEqualTo("10");
        assertThat(corrections()).isEqualTo(changes);

        jobs.reconcile();
        assertThat(cached(high)).isEqualTo("10");
        assertThat(cached(low)).isEqualTo("10");
        assertThat(cached(exact)).isEqualTo("10");
        assertThat(corrections()).isEqualTo(changes + 2);
        jobs.reconcile();
        assertThat(corrections()).isEqualTo(changes + 2);
    }

    @Test
    void changingDiscrepanciesMustBeObservedAgain() {
        var ticket = ticket(10, 1);
        set(ticket, "12");
        jobs.reconcile();
        set(ticket, "13");
        jobs.reconcile();
        assertThat(cached(ticket)).isEqualTo("13");
        jobs.reconcile();
        assertThat(cached(ticket)).isEqualTo("10");
    }

    @Test
    void closedSalesAreReconciledOnlyWithinConfiguredHoldTtl() {
        var outside = ticket(10, 1);
        var inside = ticket(10, 1);
        var now = OffsetDateTime.now(clock);
        setSaleEnd(outside, now.minus(HOLD_TTL).minusSeconds(1));
        setSaleEnd(inside, now.minus(HOLD_TTL).plusSeconds(1));
        set(outside, "3");
        var changes = corrections();
        jobs.reconcile();
        jobs.reconcile();
        assertThat(cached(outside)).isEqualTo("3");
        assertThat(corrections()).isEqualTo(changes);
        set(inside, "4");
        jobs.reconcile();
        assertThat(cached(inside)).isEqualTo("4");
        assertThat(corrections()).isEqualTo(changes);
        jobs.reconcile();
        assertThat(cached(inside)).isEqualTo("10");
        assertThat(cached(outside)).isEqualTo("3");
        assertThat(corrections()).isEqualTo(changes + 1);
    }

    @Test
    void AC7_twoHundredConcurrentBuyersWhileReconciling() throws Exception {
        var ticket = ticket(50, 1);
        var start = new CountDownLatch(1);
        var reconciling = new AtomicBoolean(true);
        var results = new ArrayList<Future<Boolean>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var reconcile =
                    executor.submit(
                            () -> {
                                do {
                                    jobs.reconcile();
                                } while (reconciling.get());
                            });
            try {
                for (int i = 0; i < 200; i++) {
                    var purchase = request(UUID.randomUUID(), item(ticket, 1)).build();
                    results.add(
                            executor.submit(
                                    () -> {
                                        start.await();
                                        try {
                                            inventory.hold(purchase);
                                            return true;
                                        } catch (SoldOutException exhausted) {
                                            return false;
                                        }
                                    }));
                }
                start.countDown();
                int successes = 0;
                for (var result : results) {
                    if (result.get(30, TimeUnit.SECONDS)) {
                        successes++;
                    }
                }
                assertThat(successes).isEqualTo(50);
            } finally {
                reconciling.set(false);
                start.countDown();
            }
            reconcile.get(5, TimeUnit.SECONDS);
        }
        var stock =
                jdbc.queryForMap(
                        "select sold_qty, held_qty from inventory.ticket_types where id = ?",
                        ticket);
        assertThat(stock).containsEntry("sold_qty", 0).containsEntry("held_qty", 50);
        jobs.reconcile();
        jobs.reconcile();
        assertThat(cached(ticket)).isEqualTo("0");
    }

    private void setSaleEnd(UUID ticket, OffsetDateTime ends) {
        jdbc.update(
                "update inventory.ticket_types set sale_starts_at = ?, sale_ends_at = ? where id ="
                        + " ?",
                ends.minusHours(1),
                ends,
                ticket);
    }

    private void set(UUID ticket, String remaining) {
        redis.opsForValue().set(redisKey(ticket), remaining);
    }

    private String cached(UUID ticket) {
        return redis.opsForValue().get(redisKey(ticket));
    }

    private double corrections() {
        return metrics.counter("inventory.reconcile.corrections").count();
    }
}
