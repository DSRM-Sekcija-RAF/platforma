-- T12a test: a duplicate client_id does not consume a seq.
-- Scenario 5: first send commits (author + client X); a retry with the SAME
-- (author_id, client_id) bumps the counter, hits message_author_client_uq and
-- the whole transaction rolls back — like the app does on a network retry.
-- After the rollback the counter is back at 1, there is one message, and the
-- NEXT sender (different client) gets seq 2, not 3.
-- Apply the T12a migration first. Fixture channel stays; nothing else persists.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/src/test/sql/t12a/t12a_dupli_client_id.sql
-- Fixture variables end in _uuid so they cannot collide with column names
-- (PL/pgSQL treats a bare name matching both as ambiguous).

\set ON_ERROR_STOP on

-- setup (committed): counter at 0, then the original send commits
BEGIN;
DO $setup$
BEGIN
    IF to_regclass('message.channel_state') IS NULL OR to_regclass('message.message') IS NULL THEN
        RAISE EXCEPTION 'Missing message.channel_state or message.message; apply the T12a migration first';
    END IF;

    INSERT INTO message.channel_state (channel_id, guild_id, last_seq)
    VALUES (
      '018f0000-0000-7000-8000-000000000441',
      '018f0000-0000-7000-8000-000000000442',
      0
    );
END;
$setup$;
INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
VALUES (
  '018f0000-0000-7000-8000-000000000441',
  '018f0000-0000-7000-8000-000000000442',
  1,
  now()
)
ON CONFLICT (channel_id) DO UPDATE
  SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
RETURNING last_seq AS prvi_seq \gset
INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
VALUES (
  '018f0000-0000-7000-8000-000000000451',
  '018f0000-0000-7000-8000-000000000441',
  '018f0000-0000-7000-8000-000000000442',
  :prvi_seq,
  '018f0000-0000-7000-8000-000000000443',
  '018f0000-0000-7000-8000-000000000461',
  'doviđenja na 18h'
);
COMMIT;

-- transakcija ponovljenog slanja: mrežni kvar je prošao, klijent šalje ISTU
-- poruku ponovo sa ISTIM client_id. Upsert uzme seq 2, INSERT pada na
-- UNIQUE (author_id, client_id), pa cela transakcija ide u ROLLBACK
-- (tačno ponašanje aplikacije iz §7.3: vrati se postojeća poruka, 200).
BEGIN;
DO $retry$
DECLARE
    b_seq bigint;
BEGIN
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
    VALUES (
      '018f0000-0000-7000-8000-000000000441',
      '018f0000-0000-7000-8000-000000000442',
      1,
      now()
    )
    ON CONFLICT (channel_id) DO UPDATE
      SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
    RETURNING last_seq INTO b_seq;

    INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
    VALUES (
      '018f0000-0000-7000-8000-000000000452',
      '018f0000-0000-7000-8000-000000000441',
      '018f0000-0000-7000-8000-000000000442',
      b_seq,
      '018f0000-0000-7000-8000-000000000443',
      '018f0000-0000-7000-8000-000000000461',
      'doviđenja na 18h'
    );
    RAISE EXCEPTION 'neočekivano: dupli (author_id, client_id) je prošao pored UNIQUE ograničenja';
EXCEPTION
    WHEN unique_violation THEN
        RAISE NOTICE 'dupli client_id je odbijen od strane baze — transakcija se poništava';
END;
$retry$;
ROLLBACK;

-- provera: jedna poruka, brojač vraćen na 1, a sledeći pošiljalac dobija 2
BEGIN;
DO $provera$
DECLARE
    channel_uuid  uuid := '018f0000-0000-7000-8000-000000000441';
    guild_uuid    uuid := '018f0000-0000-7000-8000-000000000442';
    author_uuid   uuid := '018f0000-0000-7000-8000-000000000443';
    next_msg_uuid uuid := '018f0000-0000-7000-8000-000000000453';
    next_client   uuid := '018f0000-0000-7000-8000-000000000462';
    assigned_seq  bigint;
    msg_count     integer;
    state_seq     bigint;
BEGIN
    SELECT count(*) INTO msg_count
      FROM message.message WHERE channel_id = channel_uuid;
    SELECT last_seq INTO state_seq
      FROM message.channel_state WHERE channel_id = channel_uuid;

    IF msg_count <> 1 OR state_seq <> 1 THEN
        RAISE EXCEPTION 'posle duplog client_id očekivana 1 poruka i last_seq 1; dobijeno % poruka, last_seq %',
            msg_count, state_seq;
    END IF;

    -- sledeći pošiljalac (drugi klijent) dobija prvi slobodan broj — 2, ne 3
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
    VALUES (channel_uuid, guild_uuid, 1, now())
    ON CONFLICT (channel_id) DO UPDATE
        SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
    RETURNING last_seq INTO assigned_seq;

    INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
    VALUES (next_msg_uuid, channel_uuid, guild_uuid, assigned_seq, author_uuid, next_client, 'sledeća poruka');

    IF assigned_seq <> 2 THEN
        RAISE EXCEPTION 'dupli client_id je potrošio seq: sledeći pošiljalac dobio %, a očekivano 2', assigned_seq;
    END IF;

    RAISE NOTICE 'PASS: dupli client_id nije potrošio seq — sledeći pošiljalac dobio 2';
END;
$provera$;
ROLLBACK;
