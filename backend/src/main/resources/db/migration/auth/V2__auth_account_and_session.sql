CREATE SCHEMA IF NOT EXISTS auth;

CREATE TABLE auth.account (
    id uuid PRIMARY KEY,
    email text NOT NULL,
    password_hash text NOT NULL,
    status text NOT NULL DEFAULT 'active',
    last_login_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT auth_account_status_check CHECK (status IN ('active', 'disabled'))
);

CREATE UNIQUE INDEX auth_account_email_lower_uq
    ON auth.account (lower(email));

CREATE TABLE auth.session (
    id uuid PRIMARY KEY,
    account_id uuid NOT NULL REFERENCES auth.account (id),
    refresh_token_hash bytea NOT NULL,
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT auth_session_refresh_token_hash_length_check
        CHECK (octet_length(refresh_token_hash) = 32),
    CONSTRAINT auth_session_refresh_token_hash_uq UNIQUE (refresh_token_hash)
);

CREATE INDEX auth_session_account_id_idx ON auth.session (account_id);
