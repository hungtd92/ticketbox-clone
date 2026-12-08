package vn.ticketbox.ordering;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import ticketbox.inventory.v1.GetHoldRequest;
import ticketbox.inventory.v1.GetHoldResponse;
import ticketbox.inventory.v1.ReleaseRequest;
import vn.ticketbox.inventory.api.InventoryEvents.HoldReleased;
import vn.ticketbox.inventory.api.InventoryException;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.ordering.OrderEvents.OrderCreated;
import vn.ticketbox.ordering.internal.OrderException;
import vn.ticketbox.ordering.internal.OrderStateMachine;
import vn.ticketbox.ordering.internal.OrderStore;
import vn.ticketbox.ordering.internal.OrderStore.Line;
import vn.ticketbox.ordering.internal.OrderStore.Order;
import vn.ticketbox.platform.id.UuidV7;

@Service
public class OrderService {
    record OrderView(Order order, List<Line> lines) {}

    private final InventoryPort inventoryPort;
    private final OrderStore store;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;

    OrderService(
            InventoryPort inventoryPort,
            OrderStore store,
            ApplicationEventPublisher events,
            PlatformTransactionManager transactionManager) {
        this.inventoryPort = inventoryPort;
        this.store = store;
        this.events = events;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    OrderView create(UUID userId, UUID holdId, String key) {
        if (key.isBlank() || key.length() > 128) {
            throw OrderException.invalidRequest();
        }
        var previous = store.byKey(userId, key);
        if (previous.isPresent()) {
            return replay(previous.get(), holdId);
        }
        var hold =
                inventoryPort.getHold(
                        GetHoldRequest.newBuilder().setHoldId(holdId.toString()).build());
        if (!userId.toString().equals(hold.getUserId())) {
            throw InventoryException.holdNotFound();
        }
        var order = transaction.execute(status -> createFromHold(userId, holdId, key, hold));
        if (order == null) {
            inventoryPort.release(
                    ReleaseRequest.newBuilder()
                            .setHoldId(holdId.toString())
                            .setUserId(userId.toString())
                            .setRequestId("order-limit:" + holdId)
                            .build());
            throw OrderException.limitExceeded();
        }
        return order;
    }

    private OrderView createFromHold(UUID userId, UUID holdId, String key, GetHoldResponse hold) {
        store.lock("buyer", userId);
        var previous = store.byKey(userId, key);
        if (previous.isPresent()) {
            return replay(previous.get(), holdId);
        }

        store.lock("hold", holdId);
        var expiresAt =
                Instant.ofEpochSecond(
                        hold.getExpiresAt().getSeconds(), hold.getExpiresAt().getNanos());
        if (!"active".equals(hold.getStatus())
                || !expiresAt.isAfter(Instant.now())
                || store.wasReleased(holdId)) {
            throw OrderException.holdExpired();
        }

        var existing = store.byHold(userId, holdId);
        if (existing.isPresent()) {
            var order = existing.get();
            if (order.status() != OrderStatus.pending) {
                throw OrderException.holdExpired();
            }
            store.bindKey(userId, key, order.id());
            return view(order);
        }

        var lines = new java.util.ArrayList<Line>();
        long subtotal = 0;
        for (var item : hold.getItemsList()) {
            UUID ticketTypeId = UUID.fromString(item.getTicketTypeId());
            if (store.committedQty(userId, ticketTypeId) + item.getQty() > item.getMaxPerOrder()) {
                return null;
            }
            lines.add(new Line(ticketTypeId, item.getName(), item.getQty(), item.getUnitPrice()));
            subtotal =
                    Math.addExact(
                            subtotal,
                            Math.multiplyExact((long) item.getQty(), item.getUnitPrice()));
        }
        UUID showtimeId = UUID.fromString(hold.getShowtimeId());
        var order =
                new Order(
                        UuidV7.next(),
                        holdId,
                        showtimeId,
                        OrderStatus.pending,
                        subtotal,
                        0,
                        0,
                        subtotal,
                        expiresAt.atOffset(ZoneOffset.UTC));
        store.insert(order, userId, showtimeId, key, lines);
        events.publishEvent(new OrderCreated(order.id(), userId, showtimeId, subtotal));
        return view(order);
    }

    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public Optional<Long> paymentTotal(UUID orderId) {
        return store.paymentTotal(orderId);
    }

    OrderView get(UUID userId, UUID orderId) {
        return view(store.byOwner(userId, orderId).orElseThrow(OrderException::orderNotFound));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void transition(UUID orderId, OrderStatus source, OrderStatus target) {
        if (!OrderStateMachine.allows(source, target)
                || store.transition(orderId, source, target) != 1) {
            throw OrderException.invalidStateTransition();
        }
    }

    @ApplicationModuleListener
    public void onHoldReleased(HoldReleased event) {
        var target =
                switch (event.reason()) {
                    case expired -> OrderStatus.expired;
                    case cancelled -> OrderStatus.cancelled;
                };
        store.applyRelease(event.holdId(), target);
    }

    private OrderView replay(Order order, UUID holdId) {
        if (!store.originalHold(order.id()).equals(holdId)) {
            throw OrderException.idempotencyConflict();
        }
        return view(order);
    }

    private OrderView view(Order order) {
        return new OrderView(order, store.lines(order.id()));
    }
}
