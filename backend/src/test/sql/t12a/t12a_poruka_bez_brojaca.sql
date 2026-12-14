-- T12a test: a message cannot exist without its channel counter.
-- Scenario 7: inserting a message whose channel_state row does not exist is
-- rejected by message_channel_fk (the only FK — it stays inside the message
-- schema). This is the "in real life" check of the FK verified by scenario 6.
-- Apply the T12a migration first. Uses transaction rollback; no fixtures persist.
-- Run: psql -X -v ON_ERROR_STOP=1 -d <test_database> -f backend/src/test/sql/t12a/t12a_poruka_bez_brojaca.sql

\set ON_ERROR_STOP on
BEGIN;
DO $test$
DECLARE
    channel_uuid uuid := '018f0000-0000-7000-8000-000000000481';
    guild_uuid   uuid := '018f0000-0000-7000-8000-000000000482';
    author_uuid  uuid := '018f0000-0000-7000-8000-000000000483';
    msg_uuid     uuid := '018f0000-0000-7000-8000-000000000491';
    client_uuid  uuid := '018f0000-0000-7000-8000-000000000492';
BEGIN
    IF to_regclass('message.channel_state') IS NULL OR to_regclass('message.message') IS NULL THEN
        RAISE EXCEPTION 'Missing message.channel_state or message.message; apply the T12a migration first';
    END IF;

    -- nema brojača za ovaj kanal (ni fiksnog reda) — upis poruke mora da padne
    BEGIN
        INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
        VALUES (msg_uuid, channel_uuid, guild_uuid, 1, author_uuid, client_uuid, 'poruka bez brojača');
        RAISE EXCEPTION 'neočekivano: poruka bez channel_state reda je prihvaćena';
    EXCEPTION
        WHEN foreign_key_violation THEN
            RAISE NOTICE 'poruka bez brojača kanala je odbijena od strane FK — očekivano';
    END;

    -- baza je i dalje čista: ni poruka ni brojač ne postoje
    IF EXISTS (SELECT 1 FROM message.message WHERE channel_id = channel_uuid)
       OR EXISTS (SELECT 1 FROM message.channel_state WHERE channel_id = channel_uuid) THEN
        RAISE EXCEPTION 'neuspeo upis je ostavio podatke iza sebe';
    END IF;

    RAISE NOTICE 'PASS: poruka ne može da postoji bez brojača kanala';
END;
$test$;
ROLLBACK;
