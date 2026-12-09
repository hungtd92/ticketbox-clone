CREATE TABLE checkin.tickets (
    ticket_id uuid PRIMARY KEY,
    showtime_id uuid NOT NULL,
    code text NOT NULL,
    ticket_type_name text NOT NULL,
    qr_version integer NOT NULL CHECK (qr_version > 0),
    status text NOT NULL DEFAULT 'valid' CHECK (status IN ('valid', 'revoked')),
    used_at timestamptz,
    used_scan_id uuid,
    used_gate text,
    used_device_id text,
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX checkin_tickets_showtime_idx ON checkin.tickets (showtime_id);

CREATE TABLE checkin.scans (
    scan_id uuid PRIMARY KEY,
    ticket_id uuid,
    showtime_id uuid NOT NULL,
    device_id text NOT NULL,
    gate text NOT NULL,
    scanned_at timestamptz NOT NULL,
    received_at timestamptz NOT NULL,
    outcome text NOT NULL CHECK (outcome IN (
        'accepted', 'already_used', 'wrong_showtime', 'invalid_signature', 'unknown_ticket', 'revoked'
    )),
    superseded boolean NOT NULL DEFAULT false,
    first_scanned_at timestamptz,
    first_gate text
);
