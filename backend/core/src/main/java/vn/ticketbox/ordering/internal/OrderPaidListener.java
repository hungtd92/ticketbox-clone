package vn.ticketbox.ordering.internal;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import ticketbox.inventory.v1.ConfirmRequest;
import ticketbox.inventory.v1.HoldItem;
import ticketbox.inventory.v1.HoldPurpose;
import ticketbox.inventory.v1.HoldRequest;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.inventory.api.SoldOutException;
import vn.ticketbox.ordering.OrderEvents.OrderConfirmed;
import vn.ticketbox.ordering.OrderEvents.OrderPaid;
import vn.ticketbox.ordering.OrderEvents.OrderRefundRequired;
import vn.ticketbox.ordering.PaymentEvents.PaymentFailed;
import vn.ticketbox.ordering.PaymentEvents.PaymentSucceeded;
import vn.ticketbox.ordering.internal.OrderStore.PaymentOrder;

@Component
class OrderPaidListener {
    private static final Logger LOG = LoggerFactory.getLogger(OrderPaidListener.class);

    private final OrderStore store;
    private final InventoryPort inventoryPort;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate outsideOrdering;

    OrderPaidListener(
            OrderStore store,
            InventoryPort inventoryPort,
            ApplicationEventPublisher events,
            PlatformTransactionManager transactions) {
        this.store = store;
        this.inventoryPort = inventoryPort;
        this.events = events;
        this.outsideOrdering = new TransactionTemplate(transactions);
        this.outsideOrdering.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
    }

    @ApplicationModuleListener
    public void onPaymentSucceeded(PaymentSucceeded event) {
        if (store.markPaid(event)) {
            events.publishEvent(new OrderPaid(event.orderId(), event.paymentId()));
        }
    }

    @ApplicationModuleListener
    public void onPaymentFailed(PaymentFailed event) {
        store.recordFailure(event.orderId(), event.paymentId());
    }

    @ApplicationModuleListener
    public void onOrderPaid(OrderPaid event) {
        store.lock("payment-confirmation", event.orderId());
        var pending = store.waitingForConfirmation(event.orderId(), event.paymentId());
        if (pending.isEmpty()) {
            return;
        }
        var lines =
                store.lines(event.orderId()).stream()
                        .map(
                                line ->
                                        HoldItem.newBuilder()
                                                .setTicketTypeId(line.ticketTypeId().toString())
                                                .setQty(line.qty())
                                                .build())
                        .toList();
        UUID holdId;
        try {
            holdId = outsideOrdering.execute(tx -> confirm(event.orderId(), pending.get(), lines));
        } catch (SoldOutException failure) {
            if (store.refundRequired(event.orderId(), event.paymentId())) {
                events.publishEvent(new OrderRefundRequired(event.orderId(), event.paymentId()));
                LOG.warn(
                        "Order {} requires a refund for payment {}",
                        event.orderId(),
                        event.paymentId());
            }
            return;
        }
        if (store.confirm(event.orderId(), event.paymentId(), holdId)) {
            var order = pending.get();
            events.publishEvent(
                    new OrderConfirmed(
                            event.orderId(),
                            order.userId(),
                            order.showtimeId(),
                            store.confirmedItems(event.orderId())));
        }
    }

    private UUID confirm(UUID orderId, PaymentOrder order, List<HoldItem> lines) {
        String orderKey = orderId.toString();
        UUID hold = order.holdId();
        String lateRequest = "late-" + orderKey;
        while (!confirmHold(orderKey, hold)) {
            UUID replacement =
                    UUID.fromString(
                            inventoryPort
                                    .hold(
                                            HoldRequest.newBuilder()
                                                    .setPurpose(
                                                            HoldPurpose.HOLD_PURPOSE_LATE_PAYMENT)
                                                    .setRequestId(lateRequest)
                                                    .setUserId(order.userId().toString())
                                                    .setShowtimeId(order.showtimeId().toString())
                                                    .addAllItems(lines)
                                                    .build())
                                    .getHoldId());
            hold = replacement;
            // An interrupted listener can resume after even the replacement hold expired.
            lateRequest = "late-" + orderKey + "-" + replacement;
        }
        return hold;
    }

    private boolean confirmHold(String requestId, UUID holdId) {
        var result =
                inventoryPort
                        .confirm(
                                ConfirmRequest.newBuilder()
                                        .setRequestId(requestId)
                                        .setHoldId(holdId.toString())
                                        .build())
                        .getResult();
        return switch (result) {
            case CONFIRM_RESULT_CONFIRMED, CONFIRM_RESULT_ALREADY_CONFIRMED -> true;
            case CONFIRM_RESULT_HOLD_NOT_ACTIVE -> false;
            default ->
                    throw new IllegalStateException("Inventory returned no confirmation result.");
        };
    }
}
