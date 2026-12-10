-- T12a test: a rollback returns the taken seq — no gaps in the channel.
-- Scenario 4: transaction takes seq 1 and rolls back; the next successful
-- send gets seq 1 again, not 2. The counter row is committed BEFORE the
-- rolled-back transaction (channel.created path), so the rollback undoes
-- only the taken number, not the counter itself.
-- Apply the T12a migration first. Fixture channel stays; both sends roll back.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/src/test/sql/t12a/t12a_rollback_seq.sql
-- Fixture variables end in _uuid so they cannot collide with column names
-- (PL/pgSQL treats a bare name matching both as ambiguous).

\set ON_ERROR_STOP on

-- setup (committed): the counter exists with last_seq = 0
BEGIN;
DO $setup$
BEGIN
    IF to_regclass('message.channel_state') IS NULL OR to_regclass('message.message') IS NULL THEN
        RAISE EXCEPTION 'Missing message.channel_state or message.message; apply the T12a migration first';
    END IF;

    INSERT INTO message.channel_state (channel_id, guild_id, last_seq)
    VALUES (
      '018f0000-0000-7000-8000-000000000401',
      '018f0000-0000-7000-8000-000000000402',
      0
    );
END;
$setup$;
COMMIT;

-- transakcija 1: uzme seq 1, upiše poruku, pa poništi sve (model bilo kog
--pada posle uzimanja broja: prekid veze, greška, opoziv usred transakcije)
BEGIN;
DO $pad$
DECLARE
    channel_uuid    uuid := '018f0000-0000-7000-8000-000000000401';
    guild_uuid      uuid := '018f0000-0000-7000-8000-000000000402';
    author_uuid     uuid := '018f0000-0000-7000-8000-000000000403';
    msg_uuid        uuid := '018f0000-0000-7000-8000-000000000411';
    client_uuid     uuid := '018f0000-0000-7000-8000-000000000421';
    assigned_seq    bigint;
    state_seq       bigint;
BEGIN
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
    VALUES (channel_uuid, guild_uuid, 1, now())
    ON CONFLICT (channel_id) DO UPDATE
        SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
    RETURNING last_seq INTO assigned_seq;

    INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
    VALUES (msg_uuid, channel_uuid, guild_uuid, assigned_seq, author_uuid, client_uuid, 'poruka koja pada');

    SELECT last_seq INTO state_seq
      FROM message.channel_state WHERE channel_id = channel_uuid;
    IF assigned_seq <> 1 OR state_seq <> 1 THEN
        RAISE EXCEPTION 'pre rollback-a očekivano seq 1; dobijeno dodeljeno %, stanje %',
            assigned_seq, state_seq;
    END IF;
    RAISE NOTICE 'transakcija je uzela seq 1 i poruku — sad ide ROLLBACK';
END;
$pad$;
ROLLBACK;

-- transakcija 2: sledeće slanje dobija PRVI SLOBODAN broj — 1, ne 2
BEGIN;
DO $nastavak$
DECLARE
    channel_uuid    uuid := '018f0000-0000-7000-8000-000000000401';
    guild_uuid      uuid := '018f0000-0000-7000-8000-000000000402';
    author_uuid     uuid := '018f0000-0000-7000-8000-000000000403';
    msg_uuid        uuid := '018f0000-0000-7000-8000-000000000412';
    client_uuid     uuid := '018f0000-0000-7000-8000-000000000422';
    assigned_seq    bigint;
    msg_count       integer;
    min_seq         bigint;
    max_seq         bigint;
    state_seq       bigint;
BEGIN
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
    VALUES (channel_uuid, guild_uuid, 1, now())
    ON CONFLICT (channel_id) DO UPDATE
        SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
    RETURNING last_seq INTO assigned_seq;

    INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
    VALUES (msg_uuid, channel_uuid, guild_uuid, assigned_seq, author_uuid, client_uuid, 'poruka posle pada');

    SELECT count(*), min(seq), max(seq) INTO msg_count, min_seq, max_seq
      FROM message.message WHERE channel_id = channel_uuid;
    SELECT last_seq INTO state_seq
      FROM message.channel_state WHERE channel_id = channel_uuid;

    IF assigned_seq <> 1 OR msg_count <> 1 OR min_seq <> 1 OR max_seq <> 1 OR state_seq <> 1 THEN
        RAISE EXCEPTION 'posle rollback-a očekivana jedna poruka sa seq 1 i last_seq 1; dobijeno dodeljeno %, % poruka, seq %..%, last_seq %',
            assigned_seq, msg_count, min_seq, max_seq, state_seq;
    END IF;

    RAISE NOTICE 'PASS: posle rollback-a sledeće slanje dobija seq 1 — nema rupa';
END;
$nastavak$;
ROLLBACK;
