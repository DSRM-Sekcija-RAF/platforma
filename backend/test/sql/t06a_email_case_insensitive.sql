-- T06a test: account email uniqueness is case-insensitive.
-- Apply the T06a migration first. Uses transaction rollback; no fixtures persist.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/test/sql/t06a_email_case_insensitive.sql

\set ON_ERROR_STOP on
BEGIN;
DO $test$
DECLARE
    first_account_id uuid := gen_random_uuid();
    duplicate_rejected boolean := false;
BEGIN
    IF to_regclass('auth.account') IS NULL THEN
        RAISE EXCEPTION 'Missing auth.account; apply the T06a migration first';
    END IF;

    INSERT INTO auth.account (id, email, password_hash, status, created_at)
    VALUES (first_account_id, 'T06a-Email@example.invalid', 'test-hash', 'active', now());

    BEGIN
        INSERT INTO auth.account (id, email, password_hash, status, created_at)
        VALUES (gen_random_uuid(), 't06a-email@EXAMPLE.invalid', 'test-hash', 'active', now());
    EXCEPTION WHEN unique_violation THEN
        duplicate_rejected := true;
    END;

    IF NOT duplicate_rejected THEN
        RAISE EXCEPTION 'case-insensitive duplicate email was accepted';
    END IF;
    RAISE NOTICE 'PASS: case-insensitive email uniqueness';
END;
$test$;
ROLLBACK;
