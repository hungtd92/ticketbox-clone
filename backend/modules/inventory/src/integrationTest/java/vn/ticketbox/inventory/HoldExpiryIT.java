package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.jobrunr.jobs.states.ScheduledState;
import org.jobrunr.storage.JobNotFoundException;
import org.jobrunr.storage.StorageProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.event.TransactionalEventListener;
import ticketbox.inventory.v1.ConfirmRequest;
import ticketbox.inventory.v1.ReleaseRequest;
import vn.ticketbox.inventory.api.InventoryEvents.HoldReleased;
import vn.ticketbox.inventory.api.InventoryEvents.ReleaseReason;
import vn.ticketbox.inventory.api.InventoryException;
import vn.ticketbox.inventory.internal.InventoryJobs;

@DirtiesContext
@Import(HoldExpiryIT.Observability.class)
@TestPropertySource(
        properties = {
            "ticketbox.hold-ttl=2s",
            "ticketbox.hold-sweep-interval=5s",
            "ticketbox.reconcile-interval=5s",
            "jobrunr.job-scheduler.enabled=true",
            "jobrunr.background-job-server.enabled=true",
            "jobrunr.background-job-server.poll-interval-in-seconds=5"
        })
class HoldExpiryIT extends InventoryIntegrationSupport {
    @Autowired InventoryJobs jobs;
    @Autowired StorageProvider storage;
    @Autowired SimpleMeterRegistry metrics;
    @Autowired ReleasedEvents events;

    @Test
    void AC2_scheduledExpiryRestoresDatabaseRedisAndAvailability() throws Exception {
        var ticket = ticket(7, 7);
        var hold = inventory.hold(request(buyer, item(ticket, 3)).build());
        var id = UUID.fromString(hold.getHoldId());
        var expires =
                Instant.ofEpochSecond(
                        hold.getExpiresAt().getSeconds(), hold.getExpiresAt().getNanos());
        assertThat(available(ticket)).isEqualTo(4);
        awaitScheduled(id);
        assertThat(storage.getJobById(id).getJobStatesOfType(ScheduledState.class))
                .anySatisfy(state -> assertThat(state.getScheduledAt()).isEqualTo(expires));
        long deadline =
                System.nanoTime()
                        + Duration.between(Instant.now(), expires.plusSeconds(30)).toNanos();
        awaitUntil(deadline, () -> assertReleased(id, ticket, 7, ReleaseReason.expired));
    }

    @Test
    void sweepReleasesHoldWhoseScheduledJobWasLost() throws Exception {
        var ticket = ticket(5, 5);
        var hold = inventory.hold(request(buyer, item(ticket, 2)).build());
        var id = UUID.fromString(hold.getHoldId());
        awaitScheduled(id);
        assertThat(storage.deletePermanently(id)).isEqualTo(1);
        awaitUntil(
                System.nanoTime() + Duration.ofSeconds(20).toNanos(),
                () -> assertReleased(id, ticket, 5, ReleaseReason.expired));
    }

    @Test
    void expiryAndCancellationEachReleaseOnlyOnce() throws InterruptedException {
        var ticket = ticket(8, 8);
        double expired = metrics.counter("holds.released", "reason", "expired").count();
        double cancelled = metrics.counter("holds.released", "reason", "cancelled").count();
        UUID first =
                UUID.fromString(
                        inventory.hold(request(buyer, item(ticket, 3)).build()).getHoldId());

        jobs.releaseExpiredHold(first);
        assertThat(status(first)).isEqualTo("active");
        makeDue(first);
        jobs.releaseExpiredHold(first);
        jobs.releaseExpiredHold(first);
        awaitRelease(first, ticket, 8, ReleaseReason.expired);

        UUID second =
                UUID.fromString(
                        inventory.hold(request(buyer, item(ticket, 2)).build()).getHoldId());
        inventory.release(
                ReleaseRequest.newBuilder()
                        .setHoldId(second.toString())
                        .setRequestId(UUID.randomUUID().toString())
                        .setUserId(buyer.toString())
                        .build());
        makeDue(second);
        jobs.releaseExpiredHold(second);
        assertReleased(second, ticket, 8, ReleaseReason.cancelled);
        assertThat(metrics.counter("holds.released", "reason", "expired").count())
                .isEqualTo(expired + 1);
        assertThat(metrics.counter("holds.released", "reason", "cancelled").count())
                .isEqualTo(cancelled + 1);
    }

    @Test
    void confirmRacesWithExpiryFiftyTimes() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int iteration = 0; iteration < 50; iteration++) {
                var ticket = ticket(6, 6);
                UUID id =
                        UUID.fromString(
                                inventory
                                        .hold(request(buyer, item(ticket, 2)).build())
                                        .getHoldId());
                makeDue(id);
                var confirm =
                        ConfirmRequest.newBuilder()
                                .setHoldId(id.toString())
                                .setRequestId(UUID.randomUUID().toString())
                                .build();
                var start = new CountDownLatch(1);
                var expiry =
                        executor.submit(
                                () -> {
                                    start.await();
                                    jobs.releaseExpiredHold(id);
                                    return null;
                                });
                var confirmation =
                        executor.submit(
                                () -> {
                                    start.await();
                                    try {
                                        inventory.confirm(confirm);
                                        return true;
                                    } catch (InventoryException failure) {
                                        assertThat(failure.code()).isEqualTo("hold_not_found");
                                        return false;
                                    }
                                });
                start.countDown();
                expiry.get(5, TimeUnit.SECONDS);
                if (confirmation.get(5, TimeUnit.SECONDS)) {
                    assertThat(status(id)).isEqualTo("confirmed");
                    assertThat(stock(ticket))
                            .containsEntry("sold_qty", 2)
                            .containsEntry("held_qty", 0);
                    assertThat(redis.opsForValue().get(redisKey(ticket))).isEqualTo("4");
                    assertThat(events.reasons(id)).isEmpty();
                } else {
                    awaitRelease(id, ticket, 6, ReleaseReason.expired);
                }
            }
        }
    }

    @Test
    void recurringReconciliationRepairsRedis() throws Exception {
        var ticket = ticket(5, 5);
        redis.opsForValue().set(redisKey(ticket), "11");
        awaitUntil(
                System.nanoTime() + Duration.ofSeconds(25).toNanos(),
                () -> assertThat(redis.opsForValue().get(redisKey(ticket))).isEqualTo("5"));
    }

    private void awaitScheduled(UUID id) throws InterruptedException {
        awaitUntil(
                System.nanoTime() + Duration.ofSeconds(2).toNanos(),
                () -> {
                    try {
                        storage.getJobById(id);
                    } catch (JobNotFoundException failure) {
                        throw new AssertionError("Expiry job was not scheduled for " + id, failure);
                    }
                });
    }

    private void makeDue(UUID id) {
        jdbc.update(
                "update inventory.holds set expires_at = now() - interval '1 second' where id = ?",
                id);
    }

    private String status(UUID id) {
        return jdbc.queryForObject(
                "select status from inventory.holds where id = ?", String.class, id);
    }

    private Map<String, Object> stock(UUID ticket) {
        return jdbc.queryForMap(
                "select sold_qty, held_qty from inventory.ticket_types where id = ?", ticket);
    }

    private void assertReleased(UUID id, UUID ticket, int total, ReleaseReason reason) {
        assertThat(status(id)).isEqualTo("released");
        assertThat(stock(ticket)).containsEntry("sold_qty", 0).containsEntry("held_qty", 0);
        assertThat(redis.opsForValue().get(redisKey(ticket))).isEqualTo(Integer.toString(total));
        assertThat(available(ticket)).isEqualTo(total);
        assertThat(events.reasons(id)).containsExactly(reason);
    }

    private void awaitRelease(UUID id, UUID ticket, int total, ReleaseReason reason)
            throws InterruptedException {
        awaitUntil(
                System.nanoTime() + Duration.ofSeconds(2).toNanos(),
                () -> assertReleased(id, ticket, total, reason));
    }

    private static void awaitUntil(long deadline, Runnable assertion) throws InterruptedException {
        while (true) {
            try {
                assertion.run();
                return;
            } catch (AssertionError failure) {
                if (System.nanoTime() >= deadline) {
                    throw failure;
                }
                Thread.sleep(50);
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Observability {
        @Bean
        SimpleMeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }

        @Bean
        ReleasedEvents releasedEvents() {
            return new ReleasedEvents();
        }
    }

    static class ReleasedEvents {
        private final Map<UUID, ConcurrentLinkedQueue<ReleaseReason>> observed =
                new ConcurrentHashMap<>();

        @TransactionalEventListener
        public void record(HoldReleased event) {
            observed.computeIfAbsent(event.holdId(), ignored -> new ConcurrentLinkedQueue<>())
                    .add(event.reason());
        }

        Iterable<ReleaseReason> reasons(UUID id) {
            return observed.getOrDefault(id, new ConcurrentLinkedQueue<>());
        }
    }
}
