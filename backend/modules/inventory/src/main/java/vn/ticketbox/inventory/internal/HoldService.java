package vn.ticketbox.inventory.internal;

import static org.jooq.impl.DSL.val;
import static vn.ticketbox.inventory.internal.jooq.Tables.BOOKABLE_SHOWTIMES;
import static vn.ticketbox.inventory.internal.jooq.Tables.HOLDS;
import static vn.ticketbox.inventory.internal.jooq.Tables.TICKET_TYPES;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.protobuf.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.jobrunr.scheduling.JobScheduler;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.exception.IntegrityConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskExecutor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ticketbox.inventory.v1.ConfirmResult;
import ticketbox.inventory.v1.GetAvailabilityResponse;
import ticketbox.inventory.v1.GetHoldRequest;
import ticketbox.inventory.v1.GetHoldResponse;
import ticketbox.inventory.v1.HeldTicketDetails;
import ticketbox.inventory.v1.HoldItem;
import ticketbox.inventory.v1.HoldPurpose;
import ticketbox.inventory.v1.HoldRequest;
import ticketbox.inventory.v1.HoldResponse;
import ticketbox.inventory.v1.TicketAvailability;
import vn.ticketbox.inventory.api.InventoryEvents.HoldReleased;
import vn.ticketbox.inventory.api.InventoryEvents.ReleaseReason;
import vn.ticketbox.inventory.api.InventoryException;
import vn.ticketbox.inventory.api.SoldOutException;
import vn.ticketbox.inventory.internal.jooq.tables.records.HoldsRecord;
import vn.ticketbox.inventory.internal.jooq.tables.records.TicketTypesRecord;
import vn.ticketbox.platform.id.UuidV7;
import vn.ticketbox.platform.security.QueueTokenVerifier;

@Service
public class HoldService {
    private static final Logger LOG = LoggerFactory.getLogger(HoldService.class);
    static final String ACTIVE = "active";
    private static final String CONFIRMED = "confirmed";
    private static final String RELEASED = "released";
    private static final TypeReference<List<Line>> LINES = new TypeReference<>() {};
    private static final TypeReference<TreeMap<UUID, Integer>> LEGACY_ITEMS =
            new TypeReference<>() {};

    private record Line(UUID ticketTypeId, int qty) {}

    private final DSLContext db;
    private final InventoryScripts redis;
    private final ObjectMapper json;
    private final Duration ttl;
    private final Clock clock;
    private final ObjectProvider<QueueTokenVerifier> queueTokens;
    private final ObjectProvider<JobScheduler> scheduler;
    private final TaskExecutor expiryExecutor;
    private final ApplicationEventPublisher events;
    private final InventoryMetrics metrics;

    HoldService(
            DSLContext db,
            InventoryScripts redis,
            ObjectMapper json,
            @Qualifier("inventoryClock") Clock clock,
            ObjectProvider<JobScheduler> scheduler,
            ObjectProvider<QueueTokenVerifier> queueTokens,
            @Qualifier("applicationTaskExecutor") TaskExecutor expiryExecutor,
            ApplicationEventPublisher events,
            InventoryMetrics metrics,
            @Value("${ticketbox.hold-ttl:10m}") Duration ttl) {
        if (ttl.toMillis() <= 0) {
            throw new IllegalArgumentException("Hold TTL must be positive.");
        }
        this.db = db;
        this.redis = redis;
        this.json = json;
        this.ttl = ttl;
        this.clock = clock;
        this.scheduler = scheduler;
        this.queueTokens = queueTokens;
        this.expiryExecutor = expiryExecutor;
        this.events = events;
        this.metrics = metrics;
    }

    public HoldResponse hold(HoldRequest request) {
        try {
            return reserve(request);
        } catch (InventoryException failure) {
            switch (failure.code()) {
                case "sold_out", "limit_exceeded", "queue_token_invalid" ->
                        metrics.hold(failure.code());
                default -> {}
            }
            throw failure;
        }
    }

    private HoldResponse reserve(HoldRequest request) {
        String requestId = requestId(request.getRequestId());
        boolean late = request.getPurpose() == HoldPurpose.HOLD_PURPOSE_LATE_PAYMENT;
        if (request.getPurpose() == HoldPurpose.UNRECOGNIZED) {
            throw InventoryException.invalidRequest();
        }
        UUID buyer = id(request.getUserId());
        UUID showtime = id(request.getShowtimeId());
        var lines =
                request.getItemsList().stream()
                        .map(item -> new Line(id(item.getTicketTypeId()), item.getQty()))
                        .toList();
        if (lines.isEmpty() || lines.stream().anyMatch(item -> item.qty() < 1)) {
            throw InventoryException.invalidRequest();
        }

        var items = quantities(lines);
        UUID holdId = UuidV7.next();
        // The request lock serializes only retries of the same operation.
        try {
            return db.transactionResult(
                    configuration -> {
                        var tx = configuration.dsl();
                        lockRequest(tx, "hold", requestId);
                        Boolean queueRequired =
                                late
                                        ? null
                                        : tx.select(BOOKABLE_SHOWTIMES.QUEUE_REQUIRED)
                                                .from(BOOKABLE_SHOWTIMES)
                                                .where(BOOKABLE_SHOWTIMES.SHOWTIME_ID.eq(showtime))
                                                .fetchOne(BOOKABLE_SHOWTIMES.QUEUE_REQUIRED);
                        if (Boolean.TRUE.equals(queueRequired)) {
                            var verifier = queueTokens.getIfAvailable();
                            if (verifier == null
                                    || !verifier.isValid(
                                            request.getQueueToken(),
                                            buyer.toString(),
                                            showtime.toString())) {
                                throw InventoryException.queueTokenInvalid();
                            }
                        }
                        var replay =
                                tx.selectFrom(HOLDS)
                                        .where(HOLDS.REQUEST_ID.eq(requestId))
                                        .fetchOne();
                        if (replay != null) {
                            if (!buyer.equals(replay.getUserId())
                                    || !showtime.equals(replay.getShowtimeId())
                                    || late != replay.getLatePayment()
                                    || !lines.equals(readLines(replay))) {
                                throw InventoryException.idempotencyConflict();
                            }
                            return response(replay.getId(), replay.getExpiresAt(), lines);
                        }

                        if (!late && queueRequired == null) {
                            throw InventoryException.saleNotOpen();
                        }
                        var types =
                                tx.selectFrom(TICKET_TYPES)
                                        .where(
                                                TICKET_TYPES
                                                        .SHOWTIME_ID
                                                        .eq(showtime)
                                                        .and(TICKET_TYPES.ID.in(items.keySet())))
                                        .fetchMap(TICKET_TYPES.ID);
                        var now = now();
                        items.forEach(
                                (id, qty) -> {
                                    var type = types.get(id);
                                    if (type == null && late) {
                                        throw new SoldOutException();
                                    }
                                    if (type == null
                                            || (!late
                                                    && !saleStatus(type, now, 1)
                                                            .equals("on_sale"))) {
                                        throw InventoryException.saleNotOpen();
                                    }
                                    if (!late && qty > type.getMaxPerOrder()) {
                                        throw InventoryException.limitExceeded();
                                    }
                                });
                        if (!late) {
                            lockRequest(tx, "buyer-showtime", buyer + ":" + showtime);
                            var existingHoldId = activeHoldId(tx, buyer, showtime);
                            if (existingHoldId != null) {
                                throw InventoryException.activeHoldExists(existingHoldId);
                            }
                        }

                        long reserved = -2;
                        for (int attempt = 0; attempt < 3 && reserved == -2; attempt++) {
                            types.values().forEach(type -> remaining(tx, type));
                            reserved = redis.hold(showtime, requestId, holdId, ttl, items, late);
                        }
                        if (reserved == 0) {
                            throw new SoldOutException();
                        }
                        if (reserved == -1) {
                            throw InventoryException.idempotencyConflict();
                        }
                        if (reserved != 1) {
                            throw new IllegalStateException(
                                    "Inventory cache unavailable during reservation.");
                        }

                        var allocated =
                                TICKET_TYPES
                                        .SOLD_QTY
                                        .cast(Long.class)
                                        .add(TICKET_TYPES.HELD_QTY.cast(Long.class));
                        for (var item : items.entrySet()) {
                            int qty = item.getValue();
                            int changed =
                                    tx.update(TICKET_TYPES)
                                            .set(
                                                    TICKET_TYPES.HELD_QTY,
                                                    TICKET_TYPES.HELD_QTY.add(qty))
                                            .where(
                                                    TICKET_TYPES
                                                            .ID
                                                            .eq(item.getKey())
                                                            .and(
                                                                    allocated
                                                                            .add(val((long) qty))
                                                                            .le(
                                                                                    TICKET_TYPES
                                                                                            .TOTAL_QTY
                                                                                            .cast(
                                                                                                    Long
                                                                                                            .class))))
                                            .execute();
                            if (changed == 0) {
                                throw new GuardRejected();
                            }
                        }

                        // Match the precision PostgreSQL stores so that replays return the same
                        // timestamp.
                        var created = now.truncatedTo(ChronoUnit.MICROS);
                        var expires = created.plus(ttl).truncatedTo(ChronoUnit.MICROS);
                        tx.insertInto(HOLDS)
                                .set(HOLDS.ID, holdId)
                                .set(HOLDS.REQUEST_ID, requestId)
                                .set(HOLDS.USER_ID, buyer)
                                .set(HOLDS.SHOWTIME_ID, showtime)
                                .set(HOLDS.ITEMS, writeLines(lines))
                                .set(HOLDS.CREATED_AT, created)
                                .set(HOLDS.EXPIRES_AT, expires)
                                .set(HOLDS.STATUS, ACTIVE)
                                .set(HOLDS.LATE_PAYMENT, late)
                                .execute();
                        afterCommit(
                                () -> {
                                    metrics.hold("created");
                                    enqueueExpiry(holdId, expires);
                                });
                        return response(holdId, expires, lines);
                    });
        } catch (RuntimeException failure) {
            if (failure instanceof InventoryException) {
                throw failure;
            }
            try {
                redis.release(
                        showtime,
                        requestId,
                        holdId,
                        ttl,
                        late || failure instanceof GuardRejected ? "repair" : "rollback",
                        items,
                        Map.of());
            } catch (RuntimeException compensationFailure) {
                failure.addSuppressed(compensationFailure);
            }
            if (failure instanceof GuardRejected) {
                throw new SoldOutException();
            }
            if (!late
                    && (failure instanceof IntegrityConstraintViolationException
                            || failure instanceof DuplicateKeyException)) {
                var existingHoldId = activeHoldId(db, buyer, showtime);
                if (existingHoldId != null) {
                    throw InventoryException.activeHoldExists(existingHoldId);
                }
            }
            throw failure;
        }
    }

    @Transactional(
            readOnly = true,
            propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.REPEATABLE_READ)
    public GetHoldResponse getHold(GetHoldRequest request) {
        var hold = db.selectFrom(HOLDS).where(HOLDS.ID.eq(id(request.getHoldId()))).fetchOne();
        if (hold == null) {
            throw InventoryException.holdNotFound();
        }
        var items = quantities(readLines(hold));
        var types =
                db.selectFrom(TICKET_TYPES)
                        .where(TICKET_TYPES.ID.in(items.keySet()))
                        .fetchMap(TICKET_TYPES.ID);
        var result =
                GetHoldResponse.newBuilder()
                        .setHoldId(hold.getId().toString())
                        .setUserId(hold.getUserId().toString())
                        .setShowtimeId(hold.getShowtimeId().toString())
                        .setStatus(hold.getStatus())
                        .setExpiresAt(timestamp(hold.getExpiresAt()));
        items.forEach(
                (ticketId, qty) -> {
                    var type = types.get(ticketId);
                    result.addItems(
                            HeldTicketDetails.newBuilder()
                                    .setTicketTypeId(ticketId.toString())
                                    .setName(type.getName())
                                    .setQty(qty)
                                    .setUnitPrice(type.getPrice())
                                    .setMaxPerOrder(type.getMaxPerOrder()));
                });
        return result.build();
    }

    public void release(String requestId, String holdId, String userId) {
        transition(
                requestId(requestId),
                id(holdId),
                userId.isEmpty() ? null : id(userId),
                ReleaseReason.cancelled);
    }

    public ConfirmResult confirm(String requestId, String holdId) {
        UUID id = id(holdId);
        var result = transition(requestId(requestId), id, null, null);
        if (result == ConfirmResult.CONFIRM_RESULT_HOLD_NOT_ACTIVE) {
            releaseExpiredHold(id);
        }
        return result;
    }

    void releaseExpiredHold(UUID holdId) {
        transition(null, holdId, null, ReleaseReason.expired);
    }

    private ConfirmResult transition(
            String requestId, UUID holdId, UUID buyer, ReleaseReason reason) {
        boolean release = reason != null;
        boolean expiry = reason == ReleaseReason.expired;
        String target = release ? RELEASED : CONFIRMED;
        Field<String> action = release ? HOLDS.RELEASE_REQUEST_ID : HOLDS.CONFIRM_REQUEST_ID;
        return db.transactionResult(
                configuration -> {
                    var tx = configuration.dsl();
                    HoldsRecord hold;
                    if (expiry) {
                        hold =
                                tx.update(HOLDS)
                                        .set(HOLDS.STATUS, RELEASED)
                                        .where(
                                                HOLDS.ID
                                                        .eq(holdId)
                                                        .and(HOLDS.STATUS.eq(ACTIVE))
                                                        .and(HOLDS.EXPIRES_AT.le(now())))
                                        .returning()
                                        .fetchOne();
                        if (hold == null) {
                            return ConfirmResult.CONFIRM_RESULT_UNSPECIFIED;
                        }
                    } else {
                        lockRequest(tx, target, requestId);
                        hold =
                                tx.selectFrom(HOLDS)
                                        .where(HOLDS.ID.eq(holdId))
                                        .forUpdate()
                                        .fetchOne();
                        if (hold == null || (buyer != null && !buyer.equals(hold.getUserId()))) {
                            throw InventoryException.holdNotFound();
                        }
                        if (!release
                                && !CONFIRMED.equals(hold.getStatus())
                                && (!ACTIVE.equals(hold.getStatus())
                                        || !hold.getExpiresAt().isAfter(now()))) {
                            return ConfirmResult.CONFIRM_RESULT_HOLD_NOT_ACTIVE;
                        }
                        var previous =
                                tx.select(HOLDS.ID)
                                        .from(HOLDS)
                                        .where(action.eq(requestId))
                                        .fetchOne(HOLDS.ID);
                        if (previous != null && !previous.equals(holdId)) {
                            throw InventoryException.idempotencyConflict();
                        }
                        if (!ACTIVE.equals(hold.getStatus())) {
                            return release
                                    ? ConfirmResult.CONFIRM_RESULT_UNSPECIFIED
                                    : ConfirmResult.CONFIRM_RESULT_ALREADY_CONFIRMED;
                        }
                        tx.update(HOLDS)
                                .set(HOLDS.STATUS, target)
                                .set(action, requestId)
                                .where(HOLDS.ID.eq(holdId).and(HOLDS.STATUS.eq(ACTIVE)))
                                .execute();
                    }

                    var items = quantities(readLines(hold));
                    var ceilings = new HashMap<UUID, Integer>();
                    items.forEach(
                            (id, qty) -> {
                                var ticket =
                                        tx.update(TICKET_TYPES)
                                                .set(
                                                        TICKET_TYPES.HELD_QTY,
                                                        TICKET_TYPES.HELD_QTY.sub(qty))
                                                .set(
                                                        TICKET_TYPES.SOLD_QTY,
                                                        TICKET_TYPES.SOLD_QTY.add(
                                                                release ? 0 : qty))
                                                .where(
                                                        TICKET_TYPES
                                                                .ID
                                                                .eq(id)
                                                                .and(TICKET_TYPES.HELD_QTY.ge(qty)))
                                                .returning()
                                                .fetchSingle();
                                ceilings.put(id, remainingInDatabase(ticket));
                            });
                    if (release) {
                        events.publishEvent(new HoldReleased(holdId, reason));
                        afterCommit(() -> restoreCachedInventory(hold, reason, items, ceilings));
                    } else {
                        afterCommit(metrics::confirmed);
                    }
                    return release
                            ? ConfirmResult.CONFIRM_RESULT_UNSPECIFIED
                            : ConfirmResult.CONFIRM_RESULT_CONFIRMED;
                });
    }

    private void enqueueExpiry(UUID holdId, OffsetDateTime expires) {
        try {
            JobScheduler jobs = scheduler.getIfAvailable();
            if (jobs != null) {
                // Spring still holds the transaction connection during afterCommit.
                // JobRunr needs a separate connection, so don't wait for it on this thread.
                expiryExecutor.execute(() -> scheduleExpiry(jobs, holdId, expires));
            }
        } catch (RuntimeException failure) {
            logSchedulingFailure(holdId, failure);
        }
    }

    private void scheduleExpiry(JobScheduler jobs, UUID holdId, OffsetDateTime expires) {
        try {
            jobs.<InventoryJobs>schedule(
                    holdId, expires.toInstant(), job -> job.releaseExpiredHold(holdId));
        } catch (RuntimeException failure) {
            logSchedulingFailure(holdId, failure);
        }
    }

    private static void logSchedulingFailure(UUID holdId, RuntimeException failure) {
        LOG.warn(
                "Could not schedule expiry for hold {} ({}). The sweep will pick it up.",
                holdId,
                failure.getClass().getSimpleName());
    }

    private void restoreCachedInventory(
            HoldsRecord hold,
            ReleaseReason reason,
            Map<UUID, Integer> items,
            Map<UUID, Integer> ceilings) {
        metrics.holdReleased(reason);
        try {
            redis.release(
                    hold.getShowtimeId(),
                    hold.getRequestId(),
                    hold.getId(),
                    ttl,
                    "release",
                    items,
                    ceilings);
        } catch (RuntimeException failure) {
            LOG.warn(
                    "Could not restore cached inventory for hold {}. Reconciliation will retry.",
                    hold.getId());
        }
    }

    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        action.run();
                    }
                });
    }

    private OffsetDateTime now() {
        return OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    public GetAvailabilityResponse getAvailability(String showtimeId) {
        var now = now();
        var response = GetAvailabilityResponse.newBuilder();
        db.selectFrom(TICKET_TYPES)
                .where(TICKET_TYPES.SHOWTIME_ID.eq(id(showtimeId)))
                .orderBy(TICKET_TYPES.PRICE, TICKET_TYPES.ID)
                .forEach(
                        type -> {
                            int remaining = remaining(db, type);
                            response.addItems(
                                    TicketAvailability.newBuilder()
                                            .setTicketTypeId(type.getId().toString())
                                            .setName(type.getName())
                                            .setDescription(type.getDescription())
                                            .setTotalQty(type.getTotalQty())
                                            .setSaleStartsAt(timestamp(type.getSaleStartsAt()))
                                            .setSaleEndsAt(timestamp(type.getSaleEndsAt()))
                                            .setPrice(type.getPrice())
                                            .setRemaining(remaining)
                                            .setMaxPerOrder(type.getMaxPerOrder())
                                            .setSaleStatus(saleStatus(type, now, remaining)));
                        });
        return response.build();
    }

    private int remaining(DSLContext tx, TicketTypesRecord type) {
        UUID showtime = type.getShowtimeId();
        UUID id = type.getId();
        String remaining = redis.remaining(showtime, id);
        if (remaining == null) {
            var current = tx.selectFrom(TICKET_TYPES).where(TICKET_TYPES.ID.eq(id)).fetchSingle();
            int available = remainingInDatabase(current);
            redis.initialize(showtime, id, available);
            remaining = redis.remaining(showtime, id);
            if (remaining == null) {
                return available;
            }
        }
        return Math.max(0, Integer.parseInt(remaining));
    }

    static int remainingInDatabase(TicketTypesRecord type) {
        return type.getTotalQty() - type.getSoldQty() - type.getHeldQty();
    }

    static Timestamp timestamp(OffsetDateTime value) {
        return Timestamp.newBuilder()
                .setSeconds(value.toEpochSecond())
                .setNanos(value.getNano())
                .build();
    }

    static String saleStatus(TicketTypesRecord type, OffsetDateTime now, int remaining) {
        if (now.isBefore(type.getSaleStartsAt())) {
            return "upcoming";
        }
        if (!now.isBefore(type.getSaleEndsAt())) {
            return "ended";
        }
        return remaining == 0 ? "sold_out" : "on_sale";
    }

    private static UUID activeHoldId(DSLContext tx, UUID buyer, UUID showtime) {
        return tx.select(HOLDS.ID)
                .from(HOLDS)
                .where(
                        HOLDS.USER_ID
                                .eq(buyer)
                                .and(HOLDS.SHOWTIME_ID.eq(showtime))
                                .and(HOLDS.LATE_PAYMENT.isFalse())
                                .and(HOLDS.STATUS.eq(ACTIVE)))
                .fetchOne(HOLDS.ID);
    }

    static void lockRequest(DSLContext tx, String operation, String requestId) {
        tx.fetch(
                "select pg_advisory_xact_lock(hashtextextended({0}, 0))",
                val("inventory:" + operation + ":" + requestId));
    }

    private static Map<UUID, Integer> quantities(List<Line> lines) {
        var quantities = new TreeMap<UUID, Integer>();
        lines.forEach(
                line ->
                        quantities.merge(
                                line.ticketTypeId(),
                                line.qty(),
                                (first, second) -> {
                                    if ((long) first + second > Integer.MAX_VALUE) {
                                        throw InventoryException.limitExceeded();
                                    }
                                    return first + second;
                                }));
        return quantities;
    }

    private static HoldResponse response(UUID id, OffsetDateTime expires, List<Line> lines) {
        var response =
                HoldResponse.newBuilder()
                        .setHoldId(id.toString())
                        .setExpiresAt(
                                Timestamp.newBuilder()
                                        .setSeconds(expires.toEpochSecond())
                                        .setNanos(expires.getNano()));
        lines.forEach(
                line ->
                        response.addItems(
                                HoldItem.newBuilder()
                                        .setTicketTypeId(line.ticketTypeId().toString())
                                        .setQty(line.qty())));
        return response.build();
    }

    private List<Line> readLines(HoldsRecord hold) {
        try {
            String items = hold.getItems().data();
            if (items.startsWith("{")) {
                return json.readValue(items, LEGACY_ITEMS).entrySet().stream()
                        .map(entry -> new Line(entry.getKey(), entry.getValue()))
                        .toList();
            }
            return json.readValue(items, LINES);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Stored hold items are invalid.", failure);
        }
    }

    private JSONB writeLines(List<Line> lines) {
        try {
            return JSONB.valueOf(json.writeValueAsString(lines));
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Could not serialize hold items.", failure);
        }
    }

    static UUID id(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException failure) {
            throw InventoryException.invalidRequest();
        }
    }

    static String requestId(String value) {
        if (value.isBlank() || value.length() > 128) {
            throw InventoryException.invalidRequest();
        }
        return value;
    }

    private static final class GuardRejected extends RuntimeException {}
}
