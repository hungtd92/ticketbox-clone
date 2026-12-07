package vn.ticketbox.ordering.internal;

import vn.ticketbox.ordering.OrderStatus;

public final class OrderStateMachine {
    private OrderStateMachine() {}

    public static boolean allows(OrderStatus source, OrderStatus target) {
        return switch (source) {
            case pending ->
                    target == OrderStatus.paid
                            || target == OrderStatus.expired
                            || target == OrderStatus.cancelled;
            case paid -> target == OrderStatus.refund_required || target == OrderStatus.refunded;
            case expired, cancelled -> target == OrderStatus.paid;
            case refund_required, refunded -> false;
        };
    }
}
