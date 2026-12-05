package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import ticketbox.inventory.v1.ConfirmRequest;
import ticketbox.inventory.v1.ReleaseRequest;
import vn.ticketbox.inventory.api.InventoryException;

class HoldLifecycleIT extends InventoryIntegrationSupport {
    @Test
    void concurrentReleaseRestoresStockOnceAndOnlyOwnerCanRelease() throws Exception {
        var ticket = ticket(5, 5);
        var hold = inventory.hold(request(buyer, item(ticket, 3)).build());
        var release =
                ReleaseRequest.newBuilder()
                        .setHoldId(hold.getHoldId())
                        .setRequestId(UUID.randomUUID().toString())
                        .setUserId(buyer.toString())
                        .build();
        assertThatThrownBy(
                        () ->
                                inventory.release(
                                        release.toBuilder()
                                                .setUserId(UUID.randomUUID().toString())
                                                .build()))
                .isInstanceOfSatisfying(
                        InventoryException.class,
                        failure -> assertThat(failure.code()).isEqualTo("hold_not_found"));
        twice(() -> inventory.release(release));
        assertThat(available(ticket)).isEqualTo(5);
        assertThat(
                        jdbc.queryForObject(
                                "select held_qty from inventory.ticket_types where id = ?",
                                Integer.class,
                                ticket))
                .isZero();
    }

    @Test
    void releaseRecreatesAnEvictedCounter() {
        var ticket = ticket(5, 5);
        var hold = inventory.hold(request(buyer, item(ticket, 3)).build());
        redis.delete(redisKey(ticket));
        inventory.release(
                ReleaseRequest.newBuilder()
                        .setHoldId(hold.getHoldId())
                        .setRequestId(UUID.randomUUID().toString())
                        .build());
        assertThat(redis.opsForValue().get(redisKey(ticket))).isEqualTo("5");
    }

    @Test
    void concurrentConfirmMovesHeldToSoldOnce() throws Exception {
        var ticket = ticket(5, 5);
        var hold = inventory.hold(request(buyer, item(ticket, 3)).build());
        var confirm =
                ConfirmRequest.newBuilder()
                        .setHoldId(hold.getHoldId())
                        .setRequestId(UUID.randomUUID().toString())
                        .build();
        twice(() -> inventory.confirm(confirm));
        assertThat(available(ticket)).isEqualTo(2);
        assertThat(
                        jdbc.queryForMap(
                                "select held_qty, sold_qty from inventory.ticket_types where id ="
                                        + " ?",
                                ticket))
                .containsEntry("held_qty", 0)
                .containsEntry("sold_qty", 3);
    }

    private static void twice(Runnable action) throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            java.util.concurrent.Callable<Void> execute =
                    () -> {
                        start.await();
                        action.run();
                        return null;
                    };
            var first = executor.submit(execute);
            var second = executor.submit(execute);
            start.countDown();
            first.get();
            second.get();
        }
    }
}
