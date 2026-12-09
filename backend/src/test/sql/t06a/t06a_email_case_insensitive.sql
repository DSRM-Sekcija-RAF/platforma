-- T06a test: account email uniqueness is case-insensitive.
-- Apply the T06a migration first. Uses transaction rollback; no fixtures persist.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/src/test/sql/t06a/t06a_email_case_insensitive.sql

\set ON_ERROR_STOP on
BEGIN;
DO $test$
DECLARE
    first_account_id uuid := '018f0000-0000-7000-8000-000000000601';
    duplicate_account_id uuid := '018f0000-0000-7000-8000-000000000602';
    duplicate_insert_count integer;
BEGIN
    IF to_regclass('auth.account') IS NULL THEN
        RAISE EXCEPTION 'Missing auth.account; apply the T06a migration first';
    END IF;

    IF EXISTS (SELECT 1 FROM auth.account WHERE id IN (first_account_id, duplicate_account_id))
       OR EXISTS (
            SELECT 1 FROM auth.account
             WHERE lower(email) IN ('t06a-email@example.invalid', 't06a-email@example.invalid')
       ) THEN
        RAISE EXCEPTION 'T06a fixture account ID or email is already in use; use a clean test database';
    END IF;

    INSERT INTO auth.account (id, email, password_hash, status, created_at)
    VALUES (first_account_id, 'T06a-Email@example.invalid', 'test-hash', 'active', now());

    INSERT INTO auth.account (id, email, password_hash, status, created_at)
    VALUES (duplicate_account_id, 't06a-email@EXAMPLE.invalid', 'test-hash', 'active', now())
    ON CONFLICT (lower(email)) DO NOTHING;
    GET DIAGNOSTICS duplicate_insert_count = ROW_COUNT;

    IF duplicate_insert_count <> 0 THEN
        RAISE EXCEPTION 'case-insensitive duplicate email was accepted';
    END IF;
    RAISE NOTICE 'PASS: case-insensitive email uniqueness';
END;
$test$;
ROLLBACK;
