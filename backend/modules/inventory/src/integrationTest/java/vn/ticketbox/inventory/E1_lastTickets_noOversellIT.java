package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.ticketbox.inventory.api.SoldOutException;

class E1_lastTickets_noOversellIT extends InventoryIntegrationSupport {
    @Test
    void lastTicketsAreHeldExactlyOnce() {
        var ticket = ticket(3, 3);
        inventory.hold(request(buyer, item(ticket, 3)).build());
        assertThatThrownBy(
                        () -> inventory.hold(request(UUID.randomUUID(), item(ticket, 1)).build()))
                .isInstanceOf(SoldOutException.class);
        assertThat(available(ticket)).isZero();
    }

    @Test
    void oneUnavailableTypeLeavesEveryTypeUnchanged() {
        var stocked = ticket(3, 3);
        var empty = ticket(0, 3);
        assertThatThrownBy(
                        () ->
                                inventory.hold(
                                        request(buyer, item(stocked, 2), item(empty, 1)).build()))
                .isInstanceOf(SoldOutException.class);
        assertThat(available(stocked)).isEqualTo(3);
        assertThat(
                        jdbc.queryForObject(
                                "select held_qty from inventory.ticket_types where id = ?",
                                Integer.class,
                                stocked))
                .isZero();
    }
}
