CREATE SCHEMA IF NOT EXISTS inventory;

CREATE TABLE inventory.ticket_types (
    id uuid PRIMARY KEY,
    showtime_id uuid NOT NULL,
    name text NOT NULL,
    price bigint NOT NULL CHECK (price >= 0),
    total_qty integer NOT NULL CHECK (total_qty >= 0),
    sold_qty integer NOT NULL DEFAULT 0 CHECK (sold_qty >= 0),
    held_qty integer NOT NULL DEFAULT 0 CHECK (held_qty >= 0),
    max_per_order integer NOT NULL CHECK (max_per_order >= 1),
    sale_starts_at timestamp with time zone NOT NULL,
    sale_ends_at timestamp with time zone NOT NULL,
    CHECK (sold_qty + held_qty <= total_qty),
    CHECK (sale_starts_at < sale_ends_at)
);

CREATE INDEX inventory_ticket_types_showtime ON inventory.ticket_types (showtime_id);
