package vn.ticketbox.payment;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ticketbox.api.model.MockPaymentWebhook;
import vn.ticketbox.ordering.OrderService;
import vn.ticketbox.ordering.PaymentEvents.PaymentFailed;
import vn.ticketbox.ordering.PaymentEvents.PaymentSucceeded;
import vn.ticketbox.platform.id.UuidV7;

@Service
class PaymentService {
    private static final Logger LOG = LoggerFactory.getLogger(PaymentService.class);

    enum Result {
        ACCEPTED,
        DUPLICATE,
        MISMATCH,
        UNKNOWN_ORDER
    }

    private final JdbcClient db;
    private final OrderService orders;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;

    PaymentService(
            JdbcClient db,
            OrderService orders,
            ApplicationEventPublisher events,
            PlatformTransactionManager transactionManager) {
        this.db = db;
        this.orders = orders;
        this.events = events;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    Result record(MockPaymentWebhook webhook) {
        Optional<Long> total = orders.paymentTotal(webhook.getOrderId());
        return transaction.execute(status -> insert(webhook, total));
    }

    private Result insert(MockPaymentWebhook webhook, Optional<Long> total) {
        if (total.isEmpty()) {
            boolean duplicate =
                    db.sql(
                                    "SELECT EXISTS (SELECT 1 FROM app.payments WHERE"
                                            + " provider_txn_id = :txn)")
                            .param("txn", webhook.getTxnId())
                            .query(Boolean.class)
                            .single();
            return duplicate ? Result.DUPLICATE : Result.UNKNOWN_ORDER;
        }
        boolean mismatch = total.get().longValue() != webhook.getAmount();
        String status = mismatch ? "mismatch" : webhook.getStatus().name();
        var paymentId = UuidV7.next();
        int inserted =
                db.sql(
                                """
INSERT INTO app.payments (id, order_id, provider, provider_txn_id, amount, status, occurred_at)
VALUES (:id, :order, 'mock', :txn, :amount, :status, :occurred)
ON CONFLICT (provider_txn_id) DO NOTHING
""")
                        .param("id", paymentId)
                        .param("order", webhook.getOrderId())
                        .param("txn", webhook.getTxnId())
                        .param("amount", webhook.getAmount())
                        .param("status", status)
                        .param("occurred", webhook.getOccurredAt())
                        .update();
        if (inserted == 0) {
            return Result.DUPLICATE;
        }
        LOG.info("Payment {} {} {}", webhook.getOrderId(), webhook.getTxnId(), status);
        if (mismatch) {
            return Result.MISMATCH;
        }
        events.publishEvent(
                switch (webhook.getStatus()) {
                    case SUCCEEDED ->
                            new PaymentSucceeded(
                                    paymentId,
                                    webhook.getOrderId(),
                                    webhook.getOccurredAt().toInstant());
                    case FAILED -> new PaymentFailed(paymentId, webhook.getOrderId());
                });
        return Result.ACCEPTED;
    }
}
