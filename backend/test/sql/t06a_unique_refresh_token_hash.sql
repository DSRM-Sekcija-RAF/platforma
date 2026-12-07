-- T06a test: duplicate refresh-token hashes are rejected.
-- Apply the T06a migration first. Uses transaction rollback; no fixtures persist.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/test/sql/t06a_unique_refresh_token_hash.sql

\set ON_ERROR_STOP on
BEGIN;
DO $test$
DECLARE
    test_account_id uuid := gen_random_uuid();
    duplicate_rejected boolean := false;
    token_hash bytea := decode(repeat('c', 64), 'hex');
BEGIN
    IF to_regclass('auth.account') IS NULL OR to_regclass('auth.session') IS NULL THEN
        RAISE EXCEPTION 'Missing auth.account or auth.session; apply the T06a migration first';
    END IF;

    INSERT INTO auth.account (id, email, password_hash, status, created_at)
    VALUES (test_account_id, 'T06a-token-unique@example.invalid', 'test-hash', 'active', now());

    INSERT INTO auth.session (id, account_id, refresh_token_hash, expires_at, created_at)
    VALUES (gen_random_uuid(), test_account_id, token_hash, now() + interval '7 days', now());

    BEGIN
        INSERT INTO auth.session (id, account_id, refresh_token_hash, expires_at, created_at)
        VALUES (gen_random_uuid(), test_account_id, token_hash, now() + interval '7 days', now());
    EXCEPTION WHEN unique_violation THEN
        duplicate_rejected := true;
    END;

    IF NOT duplicate_rejected THEN
        RAISE EXCEPTION 'duplicate refresh-token hash was accepted';
    END IF;
    RAISE NOTICE 'PASS: duplicate refresh-token hash rejected';
END;
$test$;
ROLLBACK;
