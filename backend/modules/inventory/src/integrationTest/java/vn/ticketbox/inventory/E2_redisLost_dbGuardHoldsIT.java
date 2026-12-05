package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.ticketbox.inventory.api.SoldOutException;

class E2_redisLost_dbGuardHoldsIT extends InventoryIntegrationSupport {
    @Test
    void inflatedRedisCannotOverbookAndMissingCounterReseeds() {
        var first = ticket(3, 3);
        var second = ticket(3, 3);
        var ticket = first.compareTo(second) > 0 ? first : second;
        var another = ticket.equals(first) ? second : first;
        inventory.hold(request(buyer, item(ticket, 2)).build());
        redis.delete(redisKey(ticket));
        assertThat(available(ticket)).isEqualTo(1);

        redis.opsForValue().set(redisKey(ticket), "3");
        assertThatThrownBy(
                        () ->
                                inventory.hold(
                                        request(
                                                        UUID.randomUUID(),
                                                        item(ticket, 2),
                                                        item(another, 1))
                                                .build()))
                .isInstanceOf(SoldOutException.class);
        assertThat(available(ticket)).isEqualTo(1);
        assertThat(available(another)).isEqualTo(3);
        assertThat(redis.opsForValue().get(redisKey(ticket))).isEqualTo("1");
    }
}
