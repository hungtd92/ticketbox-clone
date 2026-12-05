ALTER TABLE app.organizers
    DROP CONSTRAINT organizers_status_check,
    ADD CONSTRAINT organizers_status_check CHECK (status IN ('pending', 'approved', 'suspended', 'rejected')),
    ADD COLUMN review_note varchar(1000),
    ADD COLUMN submitted_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE app.events
    ADD COLUMN review_note varchar(1000),
    ADD COLUMN submitted_at timestamptz NOT NULL DEFAULT now();

CREATE TABLE app.audit_logs (
    id uuid PRIMARY KEY,
    source_event_id uuid NOT NULL UNIQUE,
    actor_user_id uuid NOT NULL,
    action text NOT NULL CHECK (action IN ('approve', 'reject')),
    target_type text NOT NULL CHECK (target_type IN ('organizer', 'event')),
    target_id uuid NOT NULL,
    note varchar(1000),
    created_at timestamptz NOT NULL
);

CREATE TABLE app.event_publication (
    id uuid PRIMARY KEY,
    listener_id text NOT NULL,
    event_type text NOT NULL,
    serialized_event text NOT NULL,
    publication_date timestamptz NOT NULL,
    completion_date timestamptz
);

CREATE INDEX event_publication_serialized_event_hash_idx ON app.event_publication USING hash(serialized_event);
CREATE INDEX event_publication_by_completion_date_idx ON app.event_publication (completion_date);

CREATE INDEX audit_logs_created_at_id_idx ON app.audit_logs (created_at DESC, id DESC);
