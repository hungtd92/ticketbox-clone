package vn.ticketbox.ordering.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.ticketbox.ordering.OrderStatus;

class OrderStateMachineTest {
    private static final Set<String> ALLOWED =
            Set.of(
                    "pending:paid",
                    "expired:paid",
                    "cancelled:paid",
                    "pending:expired",
                    "pending:cancelled",
                    "paid:refund_required",
                    "paid:refunded");

    static Stream<Arguments> transitions() {
        return Stream.of(OrderStatus.values())
                .flatMap(
                        source ->
                                Stream.of(OrderStatus.values())
                                        .map(target -> Arguments.of(source, target)));
    }

    @ParameterizedTest
    @MethodSource("transitions")
    void verifiesEveryPair(OrderStatus source, OrderStatus target) {
        assertEquals(
                ALLOWED.contains(source + ":" + target), OrderStateMachine.allows(source, target));
    }
}
