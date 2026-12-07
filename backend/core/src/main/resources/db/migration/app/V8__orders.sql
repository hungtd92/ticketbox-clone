CREATE TABLE app.orders (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL,
    showtime_id uuid NOT NULL,
    hold_id uuid NOT NULL UNIQUE,
    status text NOT NULL CHECK (status IN ('pending', 'paid', 'expired', 'cancelled', 'refund_required', 'refunded')),
    subtotal bigint NOT NULL CHECK (subtotal >= 0),
    discount bigint NOT NULL CHECK (discount >= 0),
    fee bigint NOT NULL CHECK (fee >= 0),
    total bigint NOT NULL CHECK (total >= 0 AND total = subtotal - discount + fee),
    expires_at timestamptz NOT NULL,
    idempotency_key varchar(128) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    paid_at timestamptz,
    UNIQUE (user_id, idempotency_key)
);

CREATE TABLE app.order_items (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES app.orders(id),
    ticket_type_id uuid NOT NULL,
    name text NOT NULL,
    qty integer NOT NULL CHECK (qty > 0),
    unit_price bigint NOT NULL CHECK (unit_price >= 0),
    UNIQUE (order_id, ticket_type_id)
);

CREATE INDEX orders_user_live_idx ON app.orders (user_id) WHERE status IN ('pending', 'paid');

-- Include alternate keys accepted when a hold already has a pending order.
CREATE TABLE app.order_request_keys (
    user_id uuid NOT NULL,
    idempotency_key varchar(128) NOT NULL,
    order_id uuid NOT NULL REFERENCES app.orders(id),
    PRIMARY KEY (user_id, idempotency_key)
);

-- A release may be delivered between the Inventory snapshot and order insertion.
CREATE TABLE app.order_hold_releases (
    hold_id uuid PRIMARY KEY
);
