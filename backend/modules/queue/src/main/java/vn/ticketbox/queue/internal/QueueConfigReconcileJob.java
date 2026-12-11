package vn.ticketbox.queue.internal;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.ticketbox.platform.redis.RedisLeaseLock;

@Component
class QueueConfigReconcileJob {
    private final QueueConfiguration configuration;
    private final RedisLeaseLock lease;

    QueueConfigReconcileJob(QueueConfiguration configuration, RedisLeaseLock lease) {
        this.configuration = configuration;
        this.lease = lease;
    }

    @Scheduled(fixedRate = 30000)
    void reconcile() {
        lease.tryRun("queue-config-reconcile", configuration::reconcile);
    }
}
