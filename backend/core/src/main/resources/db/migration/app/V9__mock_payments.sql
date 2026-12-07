ALTER TABLE app.orders
    ADD COLUMN payment_id uuid,
    ADD COLUMN confirmed_at timestamptz,
    ADD COLUMN original_hold_id uuid;

CREATE TABLE app.payments (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL,
    provider text NOT NULL,
    provider_txn_id varchar(128) NOT NULL UNIQUE,
    amount bigint NOT NULL CHECK (amount >= 0),
    status text NOT NULL CHECK (status IN ('SUCCEEDED', 'FAILED', 'mismatch')),
    occurred_at timestamptz NOT NULL
);

CREATE TABLE app.order_failed_payments (
    payment_id uuid PRIMARY KEY,
    order_id uuid NOT NULL
);
