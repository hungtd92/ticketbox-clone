CREATE TABLE inventory.bookable_showtimes (
    showtime_id uuid PRIMARY KEY
);

ALTER TABLE inventory.ticket_types ADD COLUMN description text NOT NULL DEFAULT '';

CREATE TABLE inventory.ticket_type_requests (
    request_id varchar(172) PRIMARY KEY,
    fingerprint bytea NOT NULL,
    response bytea NOT NULL
);
