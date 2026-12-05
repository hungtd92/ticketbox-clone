package vn.ticketbox.inventory.api;

import org.springframework.http.HttpStatus;
import vn.ticketbox.platform.error.BusinessException;

public class InventoryException extends BusinessException {
    protected InventoryException(HttpStatus status, String code, String detail) {
        super(status, code, detail);
    }

    public static InventoryException limitExceeded() {
        return new InventoryException(
                HttpStatus.BAD_REQUEST,
                "limit_exceeded",
                "Ticket quantity exceeds the order limit.");
    }

    public static InventoryException saleNotOpen() {
        return new InventoryException(
                HttpStatus.CONFLICT, "sale_not_open", "This ticket type is not on sale.");
    }

    public static InventoryException activeHoldExists() {
        return new InventoryException(
                HttpStatus.CONFLICT,
                "hold_active_exists",
                "You already have a hold for this showtime.");
    }

    public static InventoryException holdNotFound() {
        return new InventoryException(HttpStatus.NOT_FOUND, "hold_not_found", "Hold not found.");
    }

    public static InventoryException idempotencyConflict() {
        return new InventoryException(
                HttpStatus.CONFLICT,
                "idempotency_conflict",
                "This request ID was used for a different request.");
    }

    public static InventoryException invalidRequest() {
        return new InventoryException(
                HttpStatus.BAD_REQUEST, "http_400", "Invalid inventory request.");
    }
}
