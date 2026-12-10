package vn.ticketbox.queue.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.ticketbox.platform.redis.RedisLeaseLock;

@Component
@EnableScheduling
public class QueueAdmitScheduler {
    private final QueueService queue;
    private final RedisLeaseLock lease;

    private final boolean enabled;

    QueueAdmitScheduler(
            QueueService queue,
            RedisLeaseLock lease,
            @Value("${ticketbox.queue-admit-scheduler-enabled:true}") boolean enabled) {
        this.queue = queue;
        this.lease = lease;
        this.enabled = enabled;
    }

    @Scheduled(fixedRate = 1000)
    void scheduled() {
        if (enabled) admit();
    }

    public void admit() {
        lease.tryRun("queue-admit", queue::admit);
    }
}
