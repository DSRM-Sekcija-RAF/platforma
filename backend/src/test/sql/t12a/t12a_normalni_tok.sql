-- T12a test: new messages take consecutive seq numbers in an existing channel.
-- Scenario 1: channel_state row exists with last_seq = 0 (channel.created path);
-- two sends follow the §7.3 upsert and get seq 1 and 2.
-- Apply the T12a migration first. Uses transaction rollback; no fixtures persist.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/src/test/sql/t12a/t12a_normalni_tok.sql
-- Fixture variables end in _uuid so they cannot collide with column names
-- (PL/pgSQL treats a bare name matching both as ambiguous).

\set ON_ERROR_STOP on
BEGIN;
DO $test$
DECLARE
    channel_uuid       uuid := '018f0000-0000-7000-8000-000000000301';
    guild_uuid         uuid := '018f0000-0000-7000-8000-000000000302';
    author_uuid        uuid := '018f0000-0000-7000-8000-000000000303';
    first_msg_uuid     uuid := '018f0000-0000-7000-8000-000000000311';
    second_msg_uuid    uuid := '018f0000-0000-7000-8000-000000000312';
    first_client_uuid  uuid := '018f0000-0000-7000-8000-000000000321';
    second_client_uuid uuid := '018f0000-0000-7000-8000-000000000322';
    assigned_seq       bigint;
    msg_count          integer;
    min_seq            bigint;
    max_seq            bigint;
    state_seq          bigint;
    state_msg_at       timestamptz;
BEGIN
    IF to_regclass('message.channel_state') IS NULL OR to_regclass('message.message') IS NULL THEN
        RAISE EXCEPTION 'Missing message.channel_state or message.message; apply the T12a migration first';
    END IF;

    IF EXISTS (SELECT 1 FROM message.channel_state WHERE channel_id = channel_uuid)
       OR EXISTS (SELECT 1 FROM message.message WHERE channel_id = channel_uuid) THEN
        RAISE EXCEPTION 'T12a fixture channel is already in use; use a clean test database';
    END IF;

    -- channel.created path: the state row already exists, no messages yet
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq)
    VALUES (channel_uuid, guild_uuid, 0);

    -- first send: §7.3 upsert allocates the seq, the app inserts the message in the same transaction
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
    VALUES (channel_uuid, guild_uuid, 1, now())
    ON CONFLICT (channel_id) DO UPDATE
        SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
    RETURNING last_seq INTO assigned_seq;
    INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
    VALUES (first_msg_uuid, channel_uuid, guild_uuid, assigned_seq, author_uuid, first_client_uuid, 'prva poruka');

    -- second send: same flow
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
    VALUES (channel_uuid, guild_uuid, 1, now())
    ON CONFLICT (channel_id) DO UPDATE
        SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
    RETURNING last_seq INTO assigned_seq;
    INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
    VALUES (second_msg_uuid, channel_uuid, guild_uuid, assigned_seq, author_uuid, second_client_uuid, 'druga poruka');

    SELECT count(*), min(seq), max(seq) INTO msg_count, min_seq, max_seq
      FROM message.message WHERE channel_id = channel_uuid;
    SELECT last_seq, last_message_at INTO state_seq, state_msg_at
      FROM message.channel_state WHERE channel_id = channel_uuid;

    IF msg_count <> 2 OR min_seq <> 1 OR max_seq <> 2 OR state_seq <> 2 THEN
        RAISE EXCEPTION 'expected two messages with seq 1..2 and channel_state.last_seq = 2; got % messages, seq %..%, last_seq %',
            msg_count, min_seq, max_seq, state_seq;
    END IF;
    IF state_msg_at IS NULL THEN
        RAISE EXCEPTION 'channel_state.last_message_at was not set by the sends';
    END IF;

    RAISE NOTICE 'PASS: consecutive seq 1..2 over two sends in one channel';
END;
$test$;
ROLLBACK;
