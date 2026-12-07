package vn.ticketbox.ordering.internal;

import org.springframework.http.HttpStatus;
import vn.ticketbox.platform.error.BusinessException;

public final class OrderException extends BusinessException {
    private OrderException(HttpStatus status, String code, String detail) {
        super(status, code, detail);
    }

    public static OrderException orderNotFound() {
        return new OrderException(HttpStatus.NOT_FOUND, "order_not_found", "Order not found.");
    }

    public static OrderException holdExpired() {
        return new OrderException(HttpStatus.CONFLICT, "hold_expired", "Hold is no longer active.");
    }

    public static OrderException limitExceeded() {
        return new OrderException(
                HttpStatus.BAD_REQUEST,
                "limit_exceeded",
                "Ticket quantity exceeds the buyer limit.");
    }

    public static OrderException idempotencyConflict() {
        return new OrderException(
                HttpStatus.CONFLICT,
                "idempotency_conflict",
                "This key was used for a different hold.");
    }

    public static OrderException invalidStateTransition() {
        return new OrderException(
                HttpStatus.CONFLICT,
                "invalid_state_transition",
                "The order cannot change to that status.");
    }

    public static OrderException invalidRequest() {
        return new OrderException(HttpStatus.BAD_REQUEST, "http_400", "Invalid order request.");
    }
}
