-- T06a test: duplicate refresh-token hashes are rejected.
-- Apply the T06a migration first. Uses transaction rollback; no fixtures persist.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/src/test/sql/t06a/t06a_unique_refresh_token_hash.sql

\set ON_ERROR_STOP on
BEGIN;
DO $test$
DECLARE
    test_account_id uuid := '018f0000-0000-7000-8000-000000000631';
    first_session_id uuid := '018f0000-0000-7000-8000-000000000632';
    duplicate_session_id uuid := '018f0000-0000-7000-8000-000000000633';
    duplicate_insert_count integer;
    token_hash bytea := decode(repeat('c', 64), 'hex');
BEGIN
    IF to_regclass('auth.account') IS NULL OR to_regclass('auth.session') IS NULL THEN
        RAISE EXCEPTION 'Missing auth.account or auth.session; apply the T06a migration first';
    END IF;

    IF EXISTS (SELECT 1 FROM auth.account WHERE id = test_account_id OR lower(email) = 't06a-token-unique@example.invalid')
       OR EXISTS (SELECT 1 FROM auth.session WHERE id IN (first_session_id, duplicate_session_id)) THEN
        RAISE EXCEPTION 'T06a fixture ID or email is already in use; use a clean test database';
    END IF;

    INSERT INTO auth.account (id, email, password_hash, status, created_at)
    VALUES (test_account_id, 'T06a-token-unique@example.invalid', 'test-hash', 'active', now());

    INSERT INTO auth.session (id, account_id, refresh_token_hash, expires_at, created_at)
    VALUES (first_session_id, test_account_id, token_hash, now() + interval '7 days', now());

    INSERT INTO auth.session (id, account_id, refresh_token_hash, expires_at, created_at)
    VALUES (duplicate_session_id, test_account_id, token_hash, now() + interval '7 days', now())
    ON CONFLICT (refresh_token_hash) DO NOTHING;
    GET DIAGNOSTICS duplicate_insert_count = ROW_COUNT;

    IF duplicate_insert_count <> 0 THEN
        RAISE EXCEPTION 'duplicate refresh-token hash was accepted';
    END IF;
    RAISE NOTICE 'PASS: duplicate refresh-token hash rejected';
END;
$test$;
ROLLBACK;
