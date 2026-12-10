package vn.ticketbox.ordering.internal;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.ticketbox.ordering.OrderDashboardService.Position;
import vn.ticketbox.ordering.OrderDashboardService.RecentOrder;
import vn.ticketbox.ordering.OrderDashboardService.Totals;
import vn.ticketbox.ordering.OrderEvents.ConfirmedItem;
import vn.ticketbox.ordering.OrderStatus;
import vn.ticketbox.ordering.PaymentEvents.PaymentSucceeded;
import vn.ticketbox.platform.id.UuidV7;
import vn.ticketbox.platform.observability.MetricNames;

@Repository
public class OrderStore {
    public record Order(
            UUID id,
            UUID holdId,
            UUID showtimeId,
            OrderStatus status,
            long subtotal,
            long discount,
            long fee,
            long total,
            OffsetDateTime expiresAt) {}

    public record Line(UUID ticketTypeId, String name, int qty, long unitPrice) {}

    private final JdbcClient db;

    private final MeterRegistry metrics;

    OrderStore(JdbcClient db, MeterRegistry metrics) {
        this.db = db;
        this.metrics = metrics;
    }

    public record PaymentOrder(UUID holdId, UUID userId, UUID showtimeId) {}

    public Totals dashboardTotals(UUID showtimeId) {
        return db.sql(
                        """
                        SELECT coalesce(sum(total) FILTER (WHERE status = 'paid'), 0),
                               count(*) FILTER (WHERE status = 'refund_required')
                        FROM app.orders
                        WHERE showtime_id = :id AND status IN ('paid', 'refund_required')
                        """)
                .param("id", showtimeId)
                .query((row, index) -> new Totals(row.getLong(1), row.getLong(2)))
                .single();
    }

    public List<RecentOrder> dashboardOrders(UUID showtimeId, Position after) {
        String before = after == null ? "" : "AND (created_at, id) < (:createdAt, :orderId)";
        var query =
                db.sql(
                                """
WITH page AS (
    SELECT id, user_id, total, status, created_at
    FROM app.orders WHERE showtime_id = :showtime
    %s
    ORDER BY created_at DESC, id DESC LIMIT 11
)
SELECT p.*, coalesce(string_agg(i.qty || ' × ' || i.name, ', ' ORDER BY i.id), '') AS items
FROM page p LEFT JOIN app.order_items i ON i.order_id = p.id
GROUP BY p.id, p.user_id, p.total, p.status, p.created_at
ORDER BY p.created_at DESC, p.id DESC
"""
                                        .formatted(before))
                        .param("showtime", showtimeId);
        if (after != null) query.param("createdAt", after.createdAt()).param("orderId", after.id());
        return query.query(
                        (row, index) ->
                                new RecentOrder(
                                        row.getObject("id", UUID.class),
                                        row.getObject("user_id", UUID.class),
                                        row.getString("items"),
                                        row.getLong("total"),
                                        OrderStatus.valueOf(row.getString("status")),
                                        row.getObject("created_at", OffsetDateTime.class)))
                .list();
    }

    public Optional<Long> paymentTotal(UUID orderId) {
        return db.sql("SELECT total FROM app.orders WHERE id = :id")
                .param("id", orderId)
                .query(Long.class)
                .optional();
    }

    public UUID originalHold(UUID orderId) {
        return db.sql("SELECT coalesce(original_hold_id, hold_id) FROM app.orders WHERE id = :id")
                .param("id", orderId)
                .query(UUID.class)
                .single();
    }

    public boolean markPaid(PaymentSucceeded event) {
        int changed =
                db.sql(
                                """
                                UPDATE app.orders SET status = 'paid', payment_id = :payment,
                                    paid_at = :paid, updated_at = now()
                                WHERE id = :id AND status IN ('pending', 'expired', 'cancelled')
                                """)
                        .param("id", event.orderId())
                        .param("payment", event.paymentId())
                        .param("paid", event.occurredAt().atOffset(java.time.ZoneOffset.UTC))
                        .update();
        countAfterCommit(OrderStatus.paid, changed);
        return changed == 1;
    }

    public void recordFailure(UUID orderId, UUID paymentId) {
        db.sql(
                        """
                        INSERT INTO app.order_failed_payments (payment_id, order_id)
                        VALUES (:payment, :id) ON CONFLICT DO NOTHING
                        """)
                .param("id", orderId)
                .param("payment", paymentId)
                .update();
    }

    public Optional<PaymentOrder> waitingForConfirmation(UUID orderId, UUID paymentId) {
        return db.sql(
                        """
                        SELECT hold_id, user_id, showtime_id FROM app.orders
                        WHERE id = :id AND payment_id = :payment AND status = 'paid'
                          AND confirmed_at IS NULL
                        """)
                .param("id", orderId)
                .param("payment", paymentId)
                .query(PaymentOrder.class)
                .optional();
    }

    public boolean confirm(UUID orderId, UUID paymentId, UUID holdId) {
        return db.sql(
                                """
UPDATE app.orders SET original_hold_id = coalesce(original_hold_id, hold_id),
    hold_id = :hold, confirmed_at = now(), updated_at = now()
WHERE id = :id AND payment_id = :payment AND status = 'paid'
  AND confirmed_at IS NULL
""")
                        .param("id", orderId)
                        .param("payment", paymentId)
                        .param("hold", holdId)
                        .update()
                == 1;
    }

    public boolean refundRequired(UUID orderId, UUID paymentId) {
        int changed =
                db.sql(
                                """
UPDATE app.orders SET status = 'refund_required', updated_at = now()
WHERE id = :id AND payment_id = :payment AND status = 'paid'
  AND confirmed_at IS NULL
""")
                        .param("id", orderId)
                        .param("payment", paymentId)
                        .update();
        countAfterCommit(OrderStatus.refund_required, changed);
        return changed == 1;
    }

    public void lock(String scope, UUID id) {
        db.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "ordering:" + scope + ":" + id)
                .query((row, index) -> true)
                .single();
    }

    public Optional<Order> byKey(UUID userId, String key) {
        return db.sql(
                        """
                        SELECT o.* FROM app.orders o
                        JOIN app.order_request_keys k ON k.order_id = o.id
                        WHERE k.user_id = :user AND k.idempotency_key = :key
                        """)
                .param("user", userId)
                .param("key", key)
                .query(Order.class)
                .optional();
    }

    public Optional<Order> byHold(UUID userId, UUID holdId) {
        return db.sql("SELECT * FROM app.orders WHERE user_id = :user AND hold_id = :hold")
                .param("user", userId)
                .param("hold", holdId)
                .query(Order.class)
                .optional();
    }

    public Optional<Order> byOwner(UUID userId, UUID orderId) {
        return db.sql("SELECT * FROM app.orders WHERE user_id = :user AND id = :order")
                .param("user", userId)
                .param("order", orderId)
                .query(Order.class)
                .optional();
    }

    public List<ConfirmedItem> confirmedItems(UUID orderId) {
        return db.sql(
                        """
                        SELECT id AS order_item_id, ticket_type_id, name, qty FROM app.order_items
                        WHERE order_id = :order ORDER BY ticket_type_id
                        """)
                .param("order", orderId)
                .query(ConfirmedItem.class)
                .list();
    }

    public List<Line> lines(UUID orderId) {
        return db.sql(
                        """
                        SELECT ticket_type_id, name, qty, unit_price FROM app.order_items
                        WHERE order_id = :order ORDER BY ticket_type_id
                        """)
                .param("order", orderId)
                .query(Line.class)
                .list();
    }

    public long committedQty(UUID userId, UUID ticketTypeId) {
        return db.sql(
                        """
                        SELECT coalesce(sum(i.qty), 0)
                        FROM app.orders o JOIN app.order_items i ON i.order_id = o.id
                        WHERE o.user_id = :user AND i.ticket_type_id = :type
                          AND o.status IN ('pending', 'paid')
                        """)
                .param("user", userId)
                .param("type", ticketTypeId)
                .query(Long.class)
                .single();
    }

    public void insert(Order order, UUID userId, UUID showtimeId, String key, List<Line> lines) {
        db.sql(
                        """
INSERT INTO app.orders
    (id, user_id, showtime_id, hold_id, status, subtotal, discount, fee, total,
     expires_at, idempotency_key, created_at, updated_at)
VALUES (:id, :user, :showtime, :hold, 'pending', :subtotal, 0, 0, :subtotal,
        :expires, :key, now(), now())
""")
                .params(
                        Map.of(
                                "id",
                                order.id(),
                                "user",
                                userId,
                                "showtime",
                                showtimeId,
                                "hold",
                                order.holdId(),
                                "subtotal",
                                order.subtotal(),
                                "expires",
                                order.expiresAt(),
                                "key",
                                key))
                .update();
        for (Line line : lines) {
            db.sql(
                            """
INSERT INTO app.order_items (id, order_id, ticket_type_id, name, qty, unit_price)
VALUES (:id, :order, :type, :name, :qty, :price)
""")
                    .params(
                            Map.of(
                                    "id",
                                    UuidV7.next(),
                                    "order",
                                    order.id(),
                                    "type",
                                    line.ticketTypeId(),
                                    "name",
                                    line.name(),
                                    "qty",
                                    line.qty(),
                                    "price",
                                    line.unitPrice()))
                    .update();
        }
        bindKey(userId, key, order.id());
        countAfterCommit(OrderStatus.pending, 1);
    }

    public void bindKey(UUID userId, String key, UUID orderId) {
        db.sql(
                        """
                        INSERT INTO app.order_request_keys (user_id, idempotency_key, order_id)
                        VALUES (:user, :key, :order)
                        """)
                .params(Map.of("user", userId, "key", key, "order", orderId))
                .update();
    }

    public int transition(UUID orderId, OrderStatus source, OrderStatus target) {
        int changed =
                db.sql(
                                """
UPDATE app.orders SET status = :target, updated_at = now(),
    paid_at = CASE WHEN :target = 'paid' THEN now() ELSE paid_at END
WHERE id = :id AND status = :source
""")
                        .params(
                                Map.of(
                                        "id",
                                        orderId,
                                        "source",
                                        source.name(),
                                        "target",
                                        target.name()))
                        .update();
        countAfterCommit(target, changed);
        return changed;
    }

    public boolean wasReleased(UUID holdId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM app.order_hold_releases WHERE hold_id = :hold)")
                .param("hold", holdId)
                .query(Boolean.class)
                .single();
    }

    public void applyRelease(UUID holdId, OrderStatus target) {
        lock("hold", holdId);
        int changed =
                db.sql(
                                """
                                UPDATE app.orders SET status = :target, updated_at = now()
                                WHERE hold_id = :hold AND status = 'pending'
                                """)
                        .params(Map.of("hold", holdId, "target", target.name()))
                        .update();
        if (changed == 0) {
            // Preserve the release only when it could have crossed an in-flight Inventory read.
            db.sql(
                            """
INSERT INTO app.order_hold_releases (hold_id)
SELECT :hold WHERE NOT EXISTS (SELECT 1 FROM app.orders WHERE hold_id = :hold)
ON CONFLICT DO NOTHING
""")
                    .param("hold", holdId)
                    .update();
        }
        countAfterCommit(target, changed);
    }

    private void countAfterCommit(OrderStatus status, int changed) {
        if (changed == 0) return;
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        metrics.counter(MetricNames.ORDERS, "status", status.name())
                                .increment(changed);
                    }
                });
    }
}
