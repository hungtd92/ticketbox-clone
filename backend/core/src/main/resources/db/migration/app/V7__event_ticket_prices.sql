ALTER TABLE app.events ADD COLUMN min_price bigint CHECK (min_price >= 0);

CREATE TABLE app.ticket_price_events (
    event_id uuid PRIMARY KEY
);
