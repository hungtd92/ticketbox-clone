package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static ticketbox.queue.v1.QueueState.QUEUE_STATE_ADMITTED;
import static ticketbox.queue.v1.QueueState.QUEUE_STATE_EXPIRED;
import static ticketbox.queue.v1.QueueState.QUEUE_STATE_WAITING;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.ticketbox.queue.internal.QueueAdmitScheduler;

class QueueAdmitIT extends QueueIntegrationFixture {
    @Autowired QueueAdmitScheduler scheduler;

    @Test
    void noAdmissionBeforeSaleAndParallelTicksAdmitFirstFiftyLiveEntries() throws Exception {
        configure(Instant.now().plusSeconds(120));
        var users = IntStream.range(0, 55).mapToObj(index -> UUID.randomUUID()).toList();
        var entries = users.stream().map(this::join).toList();
        scheduler.admit();
        assertThat(queue.getStatus(status(users.getFirst(), entries.getFirst())).getState())
                .isEqualTo(QUEUE_STATE_WAITING);

        configure(Instant.now().minusSeconds(30));
        redis.opsForHash()
                .put(
                        prefix() + "entry:" + entries.getFirst().getQueueId(),
                        "lastSeen",
                        Long.toString(System.currentTimeMillis() - 61_000));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(scheduler::admit);
            var second = executor.submit(scheduler::admit);
            first.get();
            second.get();
        }

        for (int index = 0; index < users.size(); index++) {
            var current = queue.getStatus(status(users.get(index), entries.get(index)));
            if (index == 0) {
                assertThat(current.getState()).isEqualTo(QUEUE_STATE_EXPIRED);
            } else if (index <= 50) {
                assertThat(current.getState()).isEqualTo(QUEUE_STATE_ADMITTED);
                assertThat(current.hasQueueToken()).isTrue();
            } else {
                assertThat(current.getState()).isEqualTo(QUEUE_STATE_WAITING);
                assertThat(current.getPosition()).isEqualTo(index - 50);
            }
        }
    }
}
