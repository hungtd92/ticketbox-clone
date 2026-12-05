CREATE TABLE inventory.holds (
    id uuid PRIMARY KEY,
    request_id varchar(128) NOT NULL UNIQUE,
    user_id uuid NOT NULL,
    showtime_id uuid NOT NULL,
    items jsonb NOT NULL,
    status varchar(16) NOT NULL CHECK (status IN ('active', 'confirmed', 'released')),
    expires_at timestamp with time zone NOT NULL,
    created_at timestamp with time zone NOT NULL,
    release_request_id varchar(128) UNIQUE,
    confirm_request_id varchar(128) UNIQUE
);
