package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static ticketbox.queue.v1.QueueState.QUEUE_STATE_ADMITTED;
import static ticketbox.queue.v1.QueueState.QUEUE_STATE_WAITING;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "ticketbox.queue-admit-scheduler-enabled=true")
@DirtiesContext
class QueueAdmitSchedulerIT extends QueueIntegrationFixture {
    @Test
    void schedulerAutomaticallyAdmitsWaitingBuyerWhenSaleOpens() {
        configure(Instant.now().plusSeconds(120));
        var user = UUID.randomUUID();
        var request = status(user, join(user));
        assertThat(queue.getStatus(request).getState()).isEqualTo(QUEUE_STATE_WAITING);

        configure(Instant.now().minusSeconds(30));
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(
                        () -> {
                            var current = queue.getStatus(request);
                            assertThat(current.getState()).isEqualTo(QUEUE_STATE_ADMITTED);
                            assertThat(current.hasQueueToken()).isTrue();
                        });
    }
}
