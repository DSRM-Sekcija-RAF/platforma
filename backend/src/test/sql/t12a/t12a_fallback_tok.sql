-- T12a test: the first send creates the channel_state row when it does not exist.
-- Scenario 2: no channel_state row (fallback path of the §7.3 upsert);
-- first send inserts it with last_seq = 1, the second send updates 1 -> 2.
-- Apply the T12a migration first. Uses transaction rollback; no fixtures persist.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/src/test/sql/t12a/t12a_fallback_tok.sql
-- Fixture variables end in _uuid so they cannot collide with column names
-- (PL/pgSQL treats a bare name matching both as ambiguous).

\set ON_ERROR_STOP on
BEGIN;
DO $test$
DECLARE
    channel_uuid       uuid := '018f0000-0000-7000-8000-000000000341';
    guild_uuid         uuid := '018f0000-0000-7000-8000-000000000342';
    author_uuid        uuid := '018f0000-0000-7000-8000-000000000343';
    first_msg_uuid     uuid := '018f0000-0000-7000-8000-000000000351';
    second_msg_uuid    uuid := '018f0000-0000-7000-8000-000000000352';
    first_client_uuid  uuid := '018f0000-0000-7000-8000-000000000361';
    second_client_uuid uuid := '018f0000-0000-7000-8000-000000000362';
    assigned_seq       bigint;
    state_seq          bigint;
    state_msg_at       timestamptz;
    msg_count          integer;
    min_seq            bigint;
    max_seq            bigint;
BEGIN
    IF to_regclass('message.channel_state') IS NULL OR to_regclass('message.message') IS NULL THEN
        RAISE EXCEPTION 'Missing message.channel_state or message.message; apply the T12a migration first';
    END IF;

    IF EXISTS (SELECT 1 FROM message.channel_state WHERE channel_id = channel_uuid)
       OR EXISTS (SELECT 1 FROM message.message WHERE channel_id = channel_uuid) THEN
        RAISE EXCEPTION 'T12a fixture channel is already in use; use a clean test database';
    END IF;

    -- no channel.created listener ran: the state row must not exist yet
    IF EXISTS (SELECT 1 FROM message.channel_state WHERE channel_id = channel_uuid) THEN
        RAISE EXCEPTION 'fixture precondition failed: channel_state row already exists';
    END IF;

    -- first send: the INSERT branch of the §7.3 upsert creates the counter with last_seq = 1
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
    VALUES (channel_uuid, guild_uuid, 1, now())
    ON CONFLICT (channel_id) DO UPDATE
        SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
    RETURNING last_seq INTO assigned_seq;
    INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
    VALUES (first_msg_uuid, channel_uuid, guild_uuid, assigned_seq, author_uuid, first_client_uuid, 'prva poruka');

    SELECT last_seq, last_message_at INTO state_seq, state_msg_at
      FROM message.channel_state WHERE channel_id = channel_uuid;
    IF assigned_seq <> 1 OR state_seq <> 1 THEN
        RAISE EXCEPTION 'first send in a channel without state should allocate seq 1; got allocated %, stored %',
            assigned_seq, state_seq;
    END IF;
    IF state_msg_at IS NULL THEN
        RAISE EXCEPTION 'channel_state.last_message_at was not set by the first send';
    END IF;

    -- second send: the DO UPDATE branch continues from the created row
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
    VALUES (channel_uuid, guild_uuid, 1, now())
    ON CONFLICT (channel_id) DO UPDATE
        SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
    RETURNING last_seq INTO assigned_seq;
    INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
    VALUES (second_msg_uuid, channel_uuid, guild_uuid, assigned_seq, author_uuid, second_client_uuid, 'druga poruka');

    SELECT count(*), min(seq), max(seq) INTO msg_count, min_seq, max_seq
      FROM message.message WHERE channel_id = channel_uuid;
    SELECT last_seq INTO state_seq
      FROM message.channel_state WHERE channel_id = channel_uuid;

    IF msg_count <> 2 OR min_seq <> 1 OR max_seq <> 2 OR state_seq <> 2 THEN
        RAISE EXCEPTION 'expected two messages with seq 1..2 and channel_state.last_seq = 2; got % messages, seq %..%, last_seq %',
            msg_count, min_seq, max_seq, state_seq;
    END IF;

    RAISE NOTICE 'PASS: first send creates channel_state with last_seq 1, second continues to 2';
END;
$test$;
ROLLBACK;
