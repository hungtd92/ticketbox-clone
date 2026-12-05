package vn.ticketbox.inventory.api;

import org.springframework.http.HttpStatus;

public final class SoldOutException extends InventoryException {
    public SoldOutException() {
        super(HttpStatus.CONFLICT, "sold_out", "There are not enough tickets remaining.");
    }
}
