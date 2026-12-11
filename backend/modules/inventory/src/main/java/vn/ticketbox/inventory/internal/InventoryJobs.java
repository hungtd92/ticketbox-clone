package vn.ticketbox.inventory.internal;

import static vn.ticketbox.inventory.internal.jooq.Tables.BOOKABLE_SHOWTIMES;
import static vn.ticketbox.inventory.internal.jooq.Tables.HOLDS;
import static vn.ticketbox.inventory.internal.jooq.Tables.TICKET_TYPES;

import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.UUID;
import org.jobrunr.scheduling.JobScheduler;
import org.jooq.DSLContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.ticketbox.platform.observability.MetricLabelPrivacy;
import vn.ticketbox.platform.observability.TaskTiming;

@Component
public class InventoryJobs {
    private static final Logger LOG = LoggerFactory.getLogger(InventoryJobs.class);

    private final DSLContext db;
    private final HoldService holds;
    private final InventoryScripts redis;
    private final InventoryMetrics metrics;
    private final Clock clock;
    private final TaskTiming timing;
    private final ObjectProvider<JobScheduler> scheduler;
    private final Duration holdTtl;
    private final Duration sweepInterval;
    private final Duration reconcileInterval;

    InventoryJobs(
            DSLContext db,
            HoldService holds,
            InventoryScripts redis,
            InventoryMetrics metrics,
            TaskTiming timing,
            @Qualifier("inventoryClock") Clock clock,
            ObjectProvider<JobScheduler> scheduler,
            @Value("${ticketbox.hold-ttl:10m}") Duration holdTtl,
            @Value("${ticketbox.hold-sweep-interval:15s}") Duration sweepInterval,
            @Value("${ticketbox.reconcile-interval:60s}") Duration reconcileInterval) {
        this.db = db;
        this.holds = holds;
        this.redis = redis;
        this.metrics = metrics;
        this.timing = timing;
        this.clock = clock;
        this.scheduler = scheduler;
        this.holdTtl = holdTtl;
        this.sweepInterval = sweepInterval;
        this.reconcileInterval = reconcileInterval;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void register() {
        JobScheduler jobs = scheduler.getIfAvailable();
        if (jobs != null) {
            jobs.<InventoryJobs>scheduleRecurrently(
                    "inventory-hold-sweep", sweepInterval, job -> job.sweepExpiredHolds());
            jobs.<InventoryJobs>scheduleRecurrently(
                    "inventory-reconcile", reconcileInterval, job -> job.reconcile());
        }
    }

    public void releaseExpiredHold(UUID holdId) {
        holds.releaseExpiredHold(holdId);
    }

    public void sweepExpiredHolds() {
        timing.run("inventory_hold_sweep", this::sweep);
    }

    private void sweep() {
        db.select(HOLDS.ID)
                .from(HOLDS)
                .where(HOLDS.STATUS.eq(HoldService.ACTIVE).and(HOLDS.EXPIRES_AT.le(now())))
                .orderBy(HOLDS.EXPIRES_AT, HOLDS.ID)
                .limit(500)
                .fetch(HOLDS.ID)
                .forEach(
                        id -> {
                            try {
                                releaseExpiredHold(id);
                            } catch (RuntimeException failure) {
                                LOG.warn("Could not expire hold {}. The sweep will retry.", id);
                            }
                        });
    }

    public void reconcile() {
        timing.run("inventory_reconcile", this::reconcileInventory);
    }

    private void reconcileInventory() {
        long run = redis.beginReconcile();
        var cutoff = now().minus(holdTtl);
        var candidates =
                db.select(TICKET_TYPES.ID, TICKET_TYPES.SHOWTIME_ID)
                        .from(TICKET_TYPES)
                        .join(BOOKABLE_SHOWTIMES)
                        .on(BOOKABLE_SHOWTIMES.SHOWTIME_ID.eq(TICKET_TYPES.SHOWTIME_ID))
                        .where(TICKET_TYPES.SALE_ENDS_AT.gt(cutoff))
                        .fetch();
        Duration observationTtl = reconcileInterval.multipliedBy(3);
        for (var candidate : candidates) {
            UUID id = candidate.value1();
            UUID showtime = candidate.value2();
            String cached = redis.remaining(showtime, id);
            var current = db.selectFrom(TICKET_TYPES).where(TICKET_TYPES.ID.eq(id)).fetchOne();
            if (current == null || !current.getSaleEndsAt().isAfter(cutoff)) {
                continue;
            }

            int expected = HoldService.remainingInDatabase(current);
            if (redis.reconcile(showtime, id, cached, expected, run, observationTtl)) {
                metrics.corrected();
                LOG.warn(
                        "Corrected inventory cache for ticket type {} from {} to {}",
                        id,
                        cached,
                        expected);
            }
        }
    }

    @Scheduled(fixedDelay = 15000)
    public void refreshAvailabilityMetrics() {
        timing.run("inventory_availability_gauge", this::updateAvailabilityGauge);
    }

    private void updateAvailabilityGauge() {
        var candidates =
                db.select(TICKET_TYPES.SHOWTIME_ID, TICKET_TYPES.ID, TICKET_TYPES.NAME)
                        .from(TICKET_TYPES)
                        .join(BOOKABLE_SHOWTIMES)
                        .on(BOOKABLE_SHOWTIMES.SHOWTIME_ID.eq(TICKET_TYPES.SHOWTIME_ID))
                        .where(TICKET_TYPES.SALE_ENDS_AT.gt(now()))
                        .fetch();
        var quantities = new ArrayList<MultiGauge.Row<?>>();
        var names = new ArrayList<MultiGauge.Row<?>>();
        for (var candidate : candidates) {
            var showtime = candidate.value1();
            var ticketType = candidate.value2();
            var tags =
                    Tags.of("showtime", showtime.toString(), "ticket_type", ticketType.toString());
            names.add(
                    MultiGauge.Row.of(
                            tags.and("name", MetricLabelPrivacy.scrub(candidate.value3())), 1));
            String available = redis.remaining(showtime, ticketType);
            if (available != null) {
                quantities.add(MultiGauge.Row.of(tags, Integer.parseInt(available)));
            }
        }
        metrics.refreshAvailability(quantities, names);
    }

    private OffsetDateTime now() {
        return OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}

@Configuration(proxyBeanMethods = false)
class InventoryClockConfiguration {
    @Bean(defaultCandidate = false)
    Clock inventoryClock() {
        return Clock.systemUTC();
    }
}
