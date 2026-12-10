package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class QueueJoinConcurrencyIT extends QueueIntegrationFixture {
    @Test
    void oneThousandBuyersReceiveDistinctFifoPositionsAndKeepTheirQueueId() throws Exception {
        configure(Instant.now().minusSeconds(30));
        var users = IntStream.range(0, 1000).mapToObj(index -> UUID.randomUUID()).toList();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var jobs =
                    users.stream()
                            .map(
                                    user ->
                                            executor.submit(
                                                    () -> {
                                                        start.await();
                                                        return join(user);
                                                    }))
                            .toList();
            start.countDown();
            var positions = new java.util.ArrayList<Long>();
            for (int index = 0; index < users.size(); index++) {
                var entry = jobs.get(index).get();
                positions.add(entry.getPosition());
                var replay = join(users.get(index));
                assertThat(replay.getQueueId()).isEqualTo(entry.getQueueId());
                assertThat(replay.getPosition()).isEqualTo(entry.getPosition());
            }
            assertThat(positions)
                    .containsExactlyInAnyOrderElementsOf(
                            IntStream.rangeClosed(1, 1000)
                                    .mapToObj(index -> (long) index)
                                    .toList());
            assertThat(redis.opsForZSet().size(prefix() + "waiting")).isEqualTo(1000);
        }
    }
}
