package vn.ticketbox.inventory.api;

import java.util.Map;
import java.util.UUID;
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

    public static InventoryException activeHoldExists(UUID holdId) {
        return new InventoryException(
                HttpStatus.CONFLICT,
                "hold_active_exists",
                "You already have a hold for this showtime.") {
            @Override
            public Map<String, Object> properties() {
                return Map.of("holdId", holdId);
            }
        };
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

    public static InventoryException invalidSaleWindow() {
        return new InventoryException(
                HttpStatus.BAD_REQUEST, "invalid_sale_window", "Invalid ticket sale window.");
    }

    public static InventoryException ticketTypeLocked() {
        return new InventoryException(
                HttpStatus.CONFLICT,
                "ticket_type_locked",
                "This ticket type is locked after publication.");
    }

    public static InventoryException quantityBelowCommitted() {
        return new InventoryException(
                HttpStatus.CONFLICT,
                "quantity_below_committed",
                "Total quantity is below sold and held tickets.");
    }

    public static InventoryException ticketTypeNotFound() {
        return new InventoryException(
                HttpStatus.NOT_FOUND, "ticket_type_not_found", "Ticket type not found.");
    }

    public static InventoryException queueTokenInvalid() {
        return new InventoryException(
                HttpStatus.FORBIDDEN, "queue_token_invalid", "Vé vào phòng chờ không hợp lệ.");
    }
}
