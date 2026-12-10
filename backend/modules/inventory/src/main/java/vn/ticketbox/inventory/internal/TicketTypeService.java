package vn.ticketbox.inventory.internal;

import static vn.ticketbox.inventory.internal.HoldService.id;
import static vn.ticketbox.inventory.internal.HoldService.lockRequest;
import static vn.ticketbox.inventory.internal.HoldService.timestamp;
import static vn.ticketbox.inventory.internal.jooq.Tables.BOOKABLE_SHOWTIMES;
import static vn.ticketbox.inventory.internal.jooq.Tables.TICKET_TYPES;
import static vn.ticketbox.inventory.internal.jooq.Tables.TICKET_TYPE_REQUESTS;

import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.jooq.DSLContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ticketbox.inventory.v1.*;
import vn.ticketbox.inventory.api.InventoryEvents.TicketTypesChanged;
import vn.ticketbox.inventory.api.InventoryException;
import vn.ticketbox.inventory.internal.jooq.tables.records.TicketTypesRecord;
import vn.ticketbox.platform.id.UuidV7;

@Service
public class TicketTypeService {
    private static final Logger LOG = LoggerFactory.getLogger(TicketTypeService.class);
    private final DSLContext db;
    private final InventoryScripts redis;
    private final ApplicationEventPublisher events;

    TicketTypeService(DSLContext db, InventoryScripts redis, ApplicationEventPublisher events) {
        this.db = db;
        this.redis = redis;
        this.events = events;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ListTicketTypesResponse list(ListTicketTypesRequest request) {
        var ids = request.getShowtimeIdList().stream().map(HoldService::id).toList();
        return ListTicketTypesResponse.newBuilder()
                .addAllItems(
                        db.selectFrom(TICKET_TYPES)
                                .where(TICKET_TYPES.SHOWTIME_ID.in(ids))
                                .orderBy(TICKET_TYPES.PRICE, TICKET_TYPES.ID)
                                .fetch(TicketTypeService::item))
                .build();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public SetShowtimesBookableResponse setBookable(SetShowtimesBookableRequest request) {
        request.getShowtimeIdList().stream()
                .map(HoldService::id)
                .distinct()
                .sorted()
                .forEach(
                        showtime -> {
                            lockRequest(db, "ticket-types", showtime.toString());
                            db.insertInto(BOOKABLE_SHOWTIMES)
                                    .set(BOOKABLE_SHOWTIMES.SHOWTIME_ID, showtime)
                                    .set(
                                            BOOKABLE_SHOWTIMES.QUEUE_REQUIRED,
                                            request.getQueueRequired())
                                    .onConflict(BOOKABLE_SHOWTIMES.SHOWTIME_ID)
                                    .doUpdate()
                                    .set(
                                            BOOKABLE_SHOWTIMES.QUEUE_REQUIRED,
                                            request.getQueueRequired())
                                    .execute();
                        });
        return SetShowtimesBookableResponse.getDefaultInstance();
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public GetAvailabilitySummaryResponse summary(GetAvailabilitySummaryRequest request) {
        var ids = request.getShowtimeIdList().stream().map(HoldService::id).distinct().toList();
        var types =
                db.selectFrom(TICKET_TYPES)
                        .where(TICKET_TYPES.SHOWTIME_ID.in(ids))
                        .collect(
                                java.util.stream.Collectors.groupingBy(
                                        TicketTypesRecord::getShowtimeId));
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        var response = GetAvailabilitySummaryResponse.newBuilder();
        for (var showtime : ids) {
            List<TicketTypesRecord> rows = types.getOrDefault(showtime, List.of());
            var summary =
                    ShowtimeAvailabilitySummary.newBuilder().setShowtimeId(showtime.toString());
            var statuses =
                    rows.stream()
                            .map(row -> HoldService.saleStatus(row, now, remaining(row)))
                            .toList();
            summary.setRemainingTotal(rows.stream().mapToLong(TicketTypeService::remaining).sum())
                    .setSaleStatus(
                            statuses.contains("on_sale")
                                    ? "on_sale"
                                    : statuses.contains("upcoming")
                                            ? "upcoming"
                                            : statuses.contains("sold_out") ? "sold_out" : "ended");
            rows.stream()
                    .mapToLong(TicketTypesRecord::getPrice)
                    .min()
                    .ifPresent(summary::setMinPrice);
            response.addItems(summary);
        }
        return response.build();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public CreateTicketTypeResponse create(CreateTicketTypeRequest request) {
        var showtime = id(request.getShowtimeId());
        return CreateTicketTypeResponse.newBuilder()
                .setItem(
                        write(
                                showtime,
                                "create",
                                request.getRequestId(),
                                request.toByteArray(),
                                bookable -> {
                                    var row = db.newRecord(TICKET_TYPES);
                                    row.setId(UuidV7.next());
                                    row.setShowtimeId(showtime);
                                    row.setDescription("");
                                    row.setSoldQty(0);
                                    row.setHeldQty(0);
                                    apply(row, request.getSettings());
                                    row.insert();
                                    return item(row);
                                }))
                .build();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public UpdateTicketTypeResponse update(UpdateTicketTypeRequest request) {
        var showtime = id(request.getShowtimeId());
        return UpdateTicketTypeResponse.newBuilder()
                .setItem(
                        write(
                                showtime,
                                "update",
                                request.getRequestId(),
                                request.toByteArray(),
                                bookable -> {
                                    var row = find(showtime, id(request.getTicketTypeId()));
                                    var before = item(row).getSettings();
                                    apply(row, request.getSettings());
                                    int delta = row.getTotalQty() - before.getTotalQty();
                                    boolean increaseOnly = bookable || request.getIncreaseOnly();
                                    if (increaseOnly
                                            && !item(row).getSettings().toBuilder()
                                                    .setTotalQty(before.getTotalQty())
                                                    .build()
                                                    .equals(before)) {
                                        throw InventoryException.ticketTypeLocked();
                                    }
                                    if (db.update(TICKET_TYPES)
                                                    .set(TICKET_TYPES.NAME, row.getName())
                                                    .set(
                                                            TICKET_TYPES.DESCRIPTION,
                                                            row.getDescription())
                                                    .set(TICKET_TYPES.PRICE, row.getPrice())
                                                    .set(TICKET_TYPES.TOTAL_QTY, row.getTotalQty())
                                                    .set(
                                                            TICKET_TYPES.MAX_PER_ORDER,
                                                            row.getMaxPerOrder())
                                                    .set(
                                                            TICKET_TYPES.SALE_STARTS_AT,
                                                            row.getSaleStartsAt())
                                                    .set(
                                                            TICKET_TYPES.SALE_ENDS_AT,
                                                            row.getSaleEndsAt())
                                                    .where(TICKET_TYPES.ID.eq(row.getId()))
                                                    .and(
                                                            TICKET_TYPES
                                                                    .SOLD_QTY
                                                                    .cast(Long.class)
                                                                    .add(
                                                                            TICKET_TYPES.HELD_QTY
                                                                                    .cast(
                                                                                            Long
                                                                                                    .class))
                                                                    .le((long) row.getTotalQty()))
                                                    .execute()
                                            == 0) {
                                        throw InventoryException.quantityBelowCommitted();
                                    }
                                    if (increaseOnly && delta < 0) {
                                        throw InventoryException.ticketTypeLocked();
                                    }
                                    if (delta != 0) {
                                        resizeAfterCommit(showtime, row.getId(), delta);
                                    }
                                    return item(find(showtime, row.getId()));
                                }))
                .build();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DeleteTicketTypeResponse delete(DeleteTicketTypeRequest request) {
        var showtime = id(request.getShowtimeId());
        write(
                showtime,
                "delete",
                request.getRequestId(),
                request.toByteArray(),
                bookable -> {
                    var row = find(showtime, id(request.getTicketTypeId()));
                    if (bookable) {
                        throw InventoryException.ticketTypeLocked();
                    }
                    row.delete();
                    return TicketType.getDefaultInstance();
                });
        return DeleteTicketTypeResponse.getDefaultInstance();
    }

    private TicketType write(
            UUID showtime,
            String operation,
            String requestId,
            byte[] fingerprint,
            Function<Boolean, TicketType> change) {
        String key = operation + ":" + showtime + ":" + HoldService.requestId(requestId);
        lockRequest(db, "ticket-types", showtime.toString());
        var replay =
                db.selectFrom(TICKET_TYPE_REQUESTS)
                        .where(TICKET_TYPE_REQUESTS.REQUEST_ID.eq(key))
                        .fetchOne();
        if (replay != null) {
            if (!Arrays.equals(replay.getFingerprint(), fingerprint)) {
                throw InventoryException.idempotencyConflict();
            }
            try {
                return TicketType.parseFrom(replay.getResponse());
            } catch (InvalidProtocolBufferException ex) {
                throw new IllegalStateException("Invalid stored ticket type response", ex);
            }
        }
        var result =
                change.apply(
                        db.fetchExists(
                                BOOKABLE_SHOWTIMES, BOOKABLE_SHOWTIMES.SHOWTIME_ID.eq(showtime)));
        db.insertInto(TICKET_TYPE_REQUESTS)
                .set(TICKET_TYPE_REQUESTS.REQUEST_ID, key)
                .set(TICKET_TYPE_REQUESTS.FINGERPRINT, fingerprint)
                .set(TICKET_TYPE_REQUESTS.RESPONSE, result.toByteArray())
                .execute();
        var minPrice =
                db.select(org.jooq.impl.DSL.min(TICKET_TYPES.PRICE))
                        .from(TICKET_TYPES)
                        .where(TICKET_TYPES.SHOWTIME_ID.eq(showtime))
                        .fetchSingle()
                        .value1();
        events.publishEvent(new TicketTypesChanged(UuidV7.next(), showtime, minPrice));
        return result;
    }

    private TicketTypesRecord find(UUID showtime, UUID type) {
        var row =
                db.selectFrom(TICKET_TYPES)
                        .where(TICKET_TYPES.ID.eq(type))
                        .and(TICKET_TYPES.SHOWTIME_ID.eq(showtime))
                        .fetchOne();
        if (row == null) {
            throw InventoryException.ticketTypeNotFound();
        }
        return row;
    }

    private void resizeAfterCommit(UUID showtime, UUID type, int delta) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            redis.resize(showtime, type, delta);
                        } catch (RuntimeException ex) {
                            LOG.warn(
                                    "Could not resize cached inventory for ticket type {}."
                                            + " Reconciliation will retry.",
                                    type,
                                    ex);
                        }
                    }
                });
    }

    private static void apply(TicketTypesRecord row, TicketTypeSettings settings) {
        if (settings.hasName()) row.setName(settings.getName().strip());
        if (settings.hasDescription()) row.setDescription(settings.getDescription());
        if (settings.hasPrice()) row.setPrice(settings.getPrice());
        if (settings.hasTotalQty()) row.setTotalQty(settings.getTotalQty());
        if (settings.hasMaxPerOrder()) row.setMaxPerOrder(settings.getMaxPerOrder());
        if (settings.hasSaleStartsAt()) row.setSaleStartsAt(time(settings.getSaleStartsAt()));
        if (settings.hasSaleEndsAt()) row.setSaleEndsAt(time(settings.getSaleEndsAt()));
        if (row.getSaleStartsAt() == null
                || row.getSaleEndsAt() == null
                || !row.getSaleStartsAt().isBefore(row.getSaleEndsAt())) {
            throw InventoryException.invalidSaleWindow();
        }
        if (row.getName() == null
                || row.getName().isBlank()
                || row.getPrice() == null
                || row.getPrice() < 0
                || row.getTotalQty() == null
                || row.getTotalQty() < 0
                || row.getMaxPerOrder() == null
                || row.getMaxPerOrder() < 1) {
            throw InventoryException.invalidRequest();
        }
    }

    private static OffsetDateTime time(Timestamp value) {
        return Instant.ofEpochSecond(value.getSeconds(), value.getNanos()).atOffset(ZoneOffset.UTC);
    }

    private static int remaining(TicketTypesRecord row) {
        return row.getTotalQty() - row.getSoldQty() - row.getHeldQty();
    }

    private static TicketType item(TicketTypesRecord row) {
        return TicketType.newBuilder()
                .setId(row.getId().toString())
                .setShowtimeId(row.getShowtimeId().toString())
                .setSoldQty(row.getSoldQty())
                .setHeldQty(row.getHeldQty())
                .setSettings(
                        TicketTypeSettings.newBuilder()
                                .setName(row.getName())
                                .setDescription(row.getDescription())
                                .setPrice(row.getPrice())
                                .setTotalQty(row.getTotalQty())
                                .setMaxPerOrder(row.getMaxPerOrder())
                                .setSaleStartsAt(timestamp(row.getSaleStartsAt()))
                                .setSaleEndsAt(timestamp(row.getSaleEndsAt())))
                .build();
    }
}
