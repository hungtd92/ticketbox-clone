package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import vn.ticketbox.inventory.api.InventoryException;

class E6_limitExceededIT extends InventoryIntegrationSupport {
    @Test
    void duplicateLinesCountTowardsLimit() {
        var ticket = ticket(10, 2);
        assertThatThrownBy(
                        () ->
                                inventory.hold(
                                        request(buyer, item(ticket, 2), item(ticket, 1)).build()))
                .isInstanceOfSatisfying(
                        InventoryException.class,
                        failure -> assertThat(failure.code()).isEqualTo("limit_exceeded"));
        assertThat(available(ticket)).isEqualTo(10);
    }

    @Test
    void sameBuyerCannotCreateTwoActiveHolds() throws Exception {
        var ticket = ticket(10, 2);
        var start = new CountDownLatch(1);
        Callable<String> buy =
                () -> {
                    var request = request(buyer, item(ticket, 1)).build();
                    start.await();
                    try {
                        inventory.hold(request);
                        return "held";
                    } catch (InventoryException failure) {
                        return failure.code();
                    }
                };
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(buy);
            var second = executor.submit(buy);
            start.countDown();
            assertThat(List.of(first.get(), second.get()))
                    .containsExactlyInAnyOrder("held", "hold_active_exists");
        }
        assertThat(available(ticket)).isEqualTo(9);
    }
}
