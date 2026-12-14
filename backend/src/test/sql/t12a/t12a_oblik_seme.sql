-- T12a test: the migration created exactly the constraints the architecture requires.
-- Scenario 6 (§6.6, §10.1): UNIQUE (channel_id, seq), UNIQUE (author_id, client_id),
-- the intra-schema FK message -> channel_state, and ZERO foreign keys crossing
-- a schema boundary (fitness function from §10.1).
-- Apply the T12a migration first. Read-only over the catalog; no fixtures.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/src/test/sql/t12a/t12a_oblik_seme.sql

\set ON_ERROR_STOP on
BEGIN;
DO $test$
DECLARE
    found    integer;
    cross_fk integer;
BEGIN
    IF to_regclass('message.channel_state') IS NULL OR to_regclass('message.message') IS NULL THEN
        RAISE EXCEPTION 'Missing message.channel_state or message.message; apply the T12a migration first';
    END IF;

    -- traženi parovi (ime, tip): dva UNIQUE i jedan FK na message, PK na channel_state
    SELECT count(*) INTO found
      FROM pg_constraint c
      JOIN pg_class t ON t.oid = c.conrelid
      JOIN pg_namespace n ON n.oid = t.relnamespace
     WHERE n.nspname = 'message'
       AND ((t.relname = 'message' AND c.conname = 'message_channel_seq_uq'    AND c.contype = 'u')
        OR (t.relname = 'message' AND c.conname = 'message_author_client_uq'  AND c.contype = 'u')
        OR (t.relname = 'message' AND c.conname = 'message_channel_fk'        AND c.contype = 'f')
        OR (t.relname = 'channel_state' AND c.conname = 'channel_state_pk'    AND c.contype = 'p'));

    IF found <> 4 THEN
        RAISE EXCEPTION 'očekivana 4 ograničenja (2 UNIQUE, 1 FK, 1 PK), a katalog pokazuje %', found;
    END IF;

    -- fitness funkcija iz §10.1: nula FK-ova koji prelaze granicu šeme
    SELECT count(*) INTO cross_fk
      FROM pg_constraint con
      JOIN pg_class      sc  ON sc.oid = con.conrelid
      JOIN pg_namespace  src ON src.oid = sc.relnamespace
      JOIN pg_class      dc  ON dc.oid = con.confrelid
      JOIN pg_namespace  dst ON dst.oid = dc.relnamespace
     WHERE con.contype = 'f' AND src.nspname <> dst.nspname;

    IF cross_fk <> 0 THEN
        RAISE EXCEPTION 'katalog pokazuje % stranih ključeva preko granice šeme (§10.1 to zabranjuje)', cross_fk;
    END IF;

    RAISE NOTICE 'PASS: ograničenja postoje i nema FK-ova preko šema';
END;
$test$;
ROLLBACK;
