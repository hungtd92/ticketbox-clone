package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import vn.ticketbox.inventory.api.InventoryException;

class E5_doubleSubmit_sameHoldIT extends InventoryIntegrationSupport {
    @Test
    void simultaneousReplaysReturnIdenticalHoldAndDifferentBodyConflicts() throws Exception {
        var ticket = ticket(3, 3);
        var request = request(buyer, item(ticket, 2)).build();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first =
                    executor.submit(
                            () -> {
                                start.await();
                                return inventory.hold(request);
                            });
            var second =
                    executor.submit(
                            () -> {
                                start.await();
                                return inventory.hold(request);
                            });
            start.countDown();
            assertThat(second.get()).isEqualTo(first.get());
        }
        assertThat(available(ticket)).isEqualTo(1);
        assertThatThrownBy(
                        () ->
                                inventory.hold(
                                        request.toBuilder()
                                                .setItems(0, item(ticket, 1))
                                                .addItems(item(ticket, 1))
                                                .build()))
                .isInstanceOfSatisfying(
                        InventoryException.class,
                        failure -> assertThat(failure.code()).isEqualTo("idempotency_conflict"));
    }
}
