CREATE INDEX orders_showtime_status_created_idx ON app.orders (showtime_id, status, created_at);
CREATE INDEX orders_showtime_recent_idx ON app.orders (showtime_id, created_at DESC, id DESC);
