CREATE TABLE app.organizers (
    id uuid PRIMARY KEY,
    name varchar(200) NOT NULL,
    status text NOT NULL CHECK (status IN ('pending', 'approved', 'suspended')),
    payout_info jsonb
);

CREATE TABLE app.organizer_members (
    organizer_id uuid NOT NULL REFERENCES app.organizers(id),
    user_id uuid NOT NULL REFERENCES app.users(id),
    role text NOT NULL CHECK (role IN ('owner', 'manager', 'staff')),
    PRIMARY KEY (organizer_id, user_id)
);

CREATE INDEX organizer_members_user_idx ON app.organizer_members (user_id, organizer_id);

CREATE TABLE app.venues (
    id uuid PRIMARY KEY,
    name varchar(200) NOT NULL,
    address varchar(300) NOT NULL,
    city varchar(120) NOT NULL,
    lat double precision,
    lng double precision,
    UNIQUE (name, address, city)
);

CREATE TABLE app.events (
    id uuid PRIMARY KEY,
    organizer_id uuid NOT NULL REFERENCES app.organizers(id),
    slug text NOT NULL UNIQUE,
    title varchar(200) NOT NULL,
    category varchar(80) NOT NULL,
    description text NOT NULL,
    cover_url text,
    status text NOT NULL CHECK (status IN ('draft', 'review', 'published', 'cancelled'))
);

CREATE INDEX events_organizer_idx ON app.events (organizer_id, id);

CREATE TABLE app.showtimes (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL REFERENCES app.events(id) ON DELETE CASCADE,
    venue_id uuid NOT NULL REFERENCES app.venues(id),
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    sale_starts_at timestamptz NOT NULL,
    sale_ends_at timestamptz NOT NULL,
    queue_enabled boolean NOT NULL,
    CHECK (ends_at > starts_at AND sale_starts_at < sale_ends_at AND sale_ends_at <= starts_at)
);

CREATE INDEX showtimes_event_idx ON app.showtimes (event_id, starts_at);
