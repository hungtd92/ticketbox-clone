package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import vn.ticketbox.inventory.api.SoldOutException;

class HoldConcurrencyIT extends InventoryIntegrationSupport {
    @Test
    void fiveHundredBuyersCompeteForFiftyTickets() throws Exception {
        var ticket = ticket(50, 1);
        var start = new CountDownLatch(1);
        var results = new ArrayList<Future<Boolean>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 500; i++) {
                var request = request(UUID.randomUUID(), item(ticket, 1)).build();
                results.add(
                        executor.submit(
                                () -> {
                                    start.await();
                                    try {
                                        inventory.hold(request);
                                        return true;
                                    } catch (SoldOutException exhausted) {
                                        return false;
                                    }
                                }));
            }
            start.countDown();
            int successes = 0;
            for (var result : results) {
                if (result.get(30, TimeUnit.SECONDS)) {
                    successes++;
                }
            }
            assertThat(successes).isEqualTo(50);
        }
        assertThat(
                        jdbc.queryForObject(
                                "select held_qty from inventory.ticket_types where id = ?",
                                Integer.class,
                                ticket))
                .isEqualTo(50);
        assertThat(redis.opsForValue().get(redisKey(ticket))).isEqualTo("0");
    }
}
