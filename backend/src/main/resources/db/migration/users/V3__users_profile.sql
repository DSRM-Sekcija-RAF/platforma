CREATE SCHEMA IF NOT EXISTS users;

CREATE TABLE users.profile (
    user_id uuid PRIMARY KEY,
    display_name text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
