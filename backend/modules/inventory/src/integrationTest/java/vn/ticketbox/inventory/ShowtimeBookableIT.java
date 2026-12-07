package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import ticketbox.inventory.v1.SetShowtimesBookableRequest;
import vn.ticketbox.inventory.api.InventoryException;

class ShowtimeBookableIT extends InventoryIntegrationSupport {
    @Test
    void approvalEnablesHoldsAndCanBeReplayed() {
        var type = unbookableTicket(10, 2);
        var hold = request(buyer, item(type, 1)).build();
        assertThatThrownBy(() -> inventory.hold(hold))
                .isInstanceOfSatisfying(
                        InventoryException.class,
                        error -> assertThat(error.code()).isEqualTo("sale_not_open"));
        assertThat(redis.hasKey(redisKey(type))).isFalse();

        var approval =
                SetShowtimesBookableRequest.newBuilder().addShowtimeId(showtime.toString()).build();
        inventory.setShowtimesBookable(approval);
        inventory.setShowtimesBookable(approval);
        assertThat(inventory.hold(hold).getHoldId()).isNotBlank();
    }
}
