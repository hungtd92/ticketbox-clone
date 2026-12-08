CREATE TABLE app.tickets (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL,
    order_item_id uuid NOT NULL,
    seq integer NOT NULL CHECK (seq > 0),
    owner_user_id uuid NOT NULL,
    showtime_id uuid NOT NULL,
    ticket_type_id uuid NOT NULL,
    ticket_type_name text NOT NULL,
    code text NOT NULL UNIQUE,
    qr_payload text NOT NULL,
    version integer NOT NULL DEFAULT 1 CHECK (version > 0),
    status text NOT NULL DEFAULT 'valid' CHECK (status IN ('valid', 'used', 'transferred', 'void')),
    issued_at timestamptz NOT NULL,
    UNIQUE (order_item_id, seq)
);

CREATE INDEX tickets_owner_idx ON app.tickets (owner_user_id, showtime_id);
CREATE INDEX tickets_order_idx ON app.tickets (order_id);

CREATE TABLE app.sent_notifications (
    order_id uuid NOT NULL,
    type text NOT NULL,
    sent_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (order_id, type)
);
