package vn.ticketbox.queue.internal;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.ticketbox.platform.observability.TaskTiming;
import vn.ticketbox.platform.redis.RedisLeaseLock;

@Component
class QueueConfigReconcileJob {
    private final QueueConfiguration configuration;
    private final RedisLeaseLock lease;
    private final TaskTiming timing;

    QueueConfigReconcileJob(
            QueueConfiguration configuration, RedisLeaseLock lease, TaskTiming timing) {
        this.configuration = configuration;
        this.lease = lease;
        this.timing = timing;
    }

    @Scheduled(fixedRate = 30000)
    void reconcile() {
        timing.run(
                "queue_config_reconcile",
                () -> lease.tryRun("queue-config-reconcile", configuration::reconcile));
    }
}
