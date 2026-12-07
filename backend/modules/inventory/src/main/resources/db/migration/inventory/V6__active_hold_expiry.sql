CREATE INDEX inventory_active_hold_expiry ON inventory.holds (expires_at, id)
    WHERE status = 'active';
