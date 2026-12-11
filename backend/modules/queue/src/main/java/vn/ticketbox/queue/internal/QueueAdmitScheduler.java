package vn.ticketbox.queue.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.ticketbox.platform.observability.TaskTiming;
import vn.ticketbox.platform.redis.RedisLeaseLock;

@Component
@EnableScheduling
public class QueueAdmitScheduler {
    private final QueueService queue;
    private final RedisLeaseLock lease;
    private final TaskTiming timing;

    private final boolean enabled;

    QueueAdmitScheduler(
            QueueService queue,
            RedisLeaseLock lease,
            TaskTiming timing,
            @Value("${ticketbox.queue-admit-scheduler-enabled:true}") boolean enabled) {
        this.queue = queue;
        this.lease = lease;
        this.timing = timing;
        this.enabled = enabled;
    }

    @Scheduled(fixedRate = 1000)
    void scheduled() {
        if (enabled) timing.run("queue_admit", this::admit);
    }

    public void admit() {
        lease.tryRun("queue-admit", queue::admit);
    }
}
