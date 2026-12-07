package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import ticketbox.inventory.v1.DeleteTicketTypeRequest;
import ticketbox.inventory.v1.TicketTypeSettings;
import ticketbox.inventory.v1.UpdateTicketTypeRequest;
import vn.ticketbox.inventory.api.InventoryException;

class E10_ticketTypeManagementIT extends InventoryIntegrationSupport {
    @Test
    void E10_locksPriceAndDeletionAndGuardsCommittedStock() {
        var id = ticket(10, 2);
        inventory.hold(request(buyer, item(id, 2)).build());
        assertThatThrownBy(
                        () ->
                                inventory.updateTicketType(
                                        update(id, TicketTypeSettings.newBuilder().setPrice(0))))
                .isInstanceOfSatisfying(
                        InventoryException.class,
                        ex -> assertThat(ex.code()).isEqualTo("ticket_type_locked"));
        assertThatThrownBy(
                        () ->
                                inventory.deleteTicketType(
                                        DeleteTicketTypeRequest.newBuilder()
                                                .setShowtimeId(showtime.toString())
                                                .setTicketTypeId(id.toString())
                                                .setRequestId(UUID.randomUUID().toString())
                                                .build()))
                .isInstanceOfSatisfying(
                        InventoryException.class,
                        ex -> assertThat(ex.code()).isEqualTo("ticket_type_locked"));
        assertThatThrownBy(
                        () ->
                                inventory.updateTicketType(
                                        update(id, TicketTypeSettings.newBuilder().setTotalQty(1))))
                .isInstanceOfSatisfying(
                        InventoryException.class,
                        ex -> assertThat(ex.code()).isEqualTo("quantity_below_committed"));
    }

    @Test
    void increasingStockUpdatesRedisExactlyOnce() {
        var id = ticket(10, 2);
        assertThat(available(id)).isEqualTo(10);
        var command = update(id, TicketTypeSettings.newBuilder().setTotalQty(15));
        inventory.updateTicketType(command);
        inventory.updateTicketType(command);
        assertThat(redis.opsForValue().get(redisKey(id))).isEqualTo("15");
        assertThat(available(id)).isEqualTo(15);
    }

    @Test
    void AC7_reductionCompetingWithTwoHundredHoldsCannotOversell() throws Exception {
        var id = ticket(50, 1);
        var start = new CountDownLatch(1);
        var buyers = new ArrayList<Future<?>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 200; i++) {
                buyers.add(
                        executor.submit(
                                () -> {
                                    start.await();
                                    try {
                                        inventory.hold(
                                                request(UUID.randomUUID(), item(id, 1)).build());
                                    } catch (InventoryException ex) {
                                        assertThat(ex.code()).isEqualTo("sold_out");
                                    }
                                    return null;
                                }));
            }
            var reduction =
                    executor.submit(
                            () -> {
                                start.await();
                                assertThatThrownBy(
                                                () ->
                                                        inventory.updateTicketType(
                                                                update(
                                                                        id,
                                                                        TicketTypeSettings
                                                                                .newBuilder()
                                                                                .setTotalQty(20))))
                                        .isInstanceOfSatisfying(
                                                InventoryException.class,
                                                ex ->
                                                        assertThat(ex.code())
                                                                .isIn(
                                                                        "ticket_type_locked",
                                                                        "quantity_below_committed"));
                                return null;
                            });
            start.countDown();
            reduction.get(30, TimeUnit.SECONDS);
            for (var result : buyers) {
                result.get(30, TimeUnit.SECONDS);
            }
        }
        assertThat(available(id)).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT held_qty FROM inventory.ticket_types WHERE id = ?",
                                Integer.class,
                                id))
                .isEqualTo(50);
    }

    private UpdateTicketTypeRequest update(UUID type, TicketTypeSettings.Builder settings) {
        return UpdateTicketTypeRequest.newBuilder()
                .setShowtimeId(showtime.toString())
                .setTicketTypeId(type.toString())
                .setRequestId(UUID.randomUUID().toString())
                .setSettings(settings)
                .build();
    }
}
