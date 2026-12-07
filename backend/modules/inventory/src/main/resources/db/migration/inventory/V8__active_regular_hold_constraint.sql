DROP INDEX inventory.inventory_one_active_hold_per_buyer;
CREATE UNIQUE INDEX inventory_one_active_hold_per_buyer
    ON inventory.holds (user_id, showtime_id)
    WHERE status = 'active' AND NOT late_payment;
