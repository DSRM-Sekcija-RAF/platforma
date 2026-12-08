-- T06a test: profile uses the account ID and auth/users have no cross-schema FK.
-- Apply the T06a migration first. Uses transaction rollback; no fixtures persist.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/src/test/sql/t06a/t06a_profile_id_without_cross_schema_fk.sql

\set ON_ERROR_STOP on
BEGIN;
DO $test$
DECLARE
    test_account_id uuid := '018f0000-0000-7000-8000-000000000641';
    cross_schema_fk_count integer;
BEGIN
    IF to_regclass('auth.account') IS NULL OR to_regclass('users.profile') IS NULL THEN
        RAISE EXCEPTION 'Missing auth.account or users.profile; apply the T06a migration first';
    END IF;

    IF EXISTS (SELECT 1 FROM auth.account WHERE id = test_account_id OR lower(email) = 't06a-profile@example.invalid')
       OR EXISTS (SELECT 1 FROM users.profile WHERE user_id = test_account_id) THEN
        RAISE EXCEPTION 'T06a fixture ID or email is already in use; use a clean test database';
    END IF;

    INSERT INTO auth.account (id, email, password_hash, status, created_at)
    VALUES (test_account_id, 'T06a-profile@example.invalid', 'test-hash', 'active', now());

    INSERT INTO users.profile (user_id, display_name, created_at)
    VALUES (test_account_id, 'T06a Regression', now());

    IF NOT EXISTS (SELECT 1 FROM users.profile p WHERE p.user_id = test_account_id) THEN
        RAISE EXCEPTION 'profile did not retain the account ID as user_id';
    END IF;

    SELECT count(*)
      INTO cross_schema_fk_count
      FROM pg_constraint fk
      JOIN pg_class source_table ON source_table.oid = fk.conrelid
      JOIN pg_namespace source_schema ON source_schema.oid = source_table.relnamespace
      JOIN pg_class target_table ON target_table.oid = fk.confrelid
      JOIN pg_namespace target_schema ON target_schema.oid = target_table.relnamespace
     WHERE fk.contype = 'f'
       AND (
            (source_schema.nspname = 'auth' AND target_schema.nspname = 'users')
            OR
            (source_schema.nspname = 'users' AND target_schema.nspname = 'auth')
       );

    IF cross_schema_fk_count <> 0 THEN
        RAISE EXCEPTION 'a foreign key exists between auth and users schemas';
    END IF;
    RAISE NOTICE 'PASS: profile reuses account ID without cross-schema foreign key';
END;
$test$;
ROLLBACK;
