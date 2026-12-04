CREATE TABLE app.users (
    id uuid PRIMARY KEY,
    email text NOT NULL,
    name text,
    phone text,
    role text NOT NULL CHECK (role IN ('buyer', 'organizer', 'staff', 'admin')),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX users_email_lower_key ON app.users (lower(email));

CREATE TABLE app.refresh_tokens (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES app.users (id),
    family_id uuid NOT NULL REFERENCES app.refresh_tokens (id),
    token_hash bytea NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz
);

CREATE INDEX refresh_tokens_family_idx ON app.refresh_tokens (family_id);
