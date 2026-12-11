CREATE TABLE queue.showtime_queue_config (
    showtime_id uuid PRIMARY KEY,
    enabled boolean NOT NULL,
    sale_starts_at timestamptz NOT NULL,
    sale_ends_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX showtime_queue_config_sale_ends_idx
    ON queue.showtime_queue_config (sale_ends_at);
