-- T12a scenario 3, sesija B: dokazuje da čeka na bravi koju drži sesija A,
-- a posle A-ovog commit-a dobija sledeći seq (2), ne isti kao A.
-- Pokreće je t12a.sh uporedo sa t12a_konkurentno_a.sql.
-- Koordinacija preko $T12A_DIR (čeka fajl a_locked koji A napravi).
-- Scenario: MVP_arhitektura §7.3, §10.1; issue #32.

\set ON_ERROR_STOP on

-- sačekaj (najviše ~20 s) da A javi da drži bravu
\! for i in $(seq 1 200); do [ -f "$T12A_DIR/a_locked" ] && break; sleep 0.1; done
\! test -f "$T12A_DIR/a_locked"

DO $guard$
BEGIN
    IF to_regclass('message.channel_state') IS NULL OR to_regclass('message.message') IS NULL THEN
        RAISE EXCEPTION 'Missing message.channel_state or message.message; apply the T12a migration first';
    END IF;
END;
$guard$;

BEGIN;

-- pokušaj 1: kratak lock_timeout. A i dalje drži bravu, pa upit mora da istekne.
--   * ako istekne (lock_not_available) → dokaz da B zaista čeka na A;
--   * ako bi uspeo, ovo je greška (znači bravu niko ne drži) i test pada.
DO $b1$
DECLARE
    b_seq bigint;
BEGIN
    PERFORM set_config('lock_timeout', '300ms', true);
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
    VALUES (
      '018f0000-0000-7000-8000-000000000381',
      '018f0000-0000-7000-8000-000000000382',
      1,
      now()
    )
    ON CONFLICT (channel_id) DO UPDATE
      SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
    RETURNING last_seq INTO b_seq;
    RAISE EXCEPTION 'neočekivano: B je dobio seq % iako A drži bravu', b_seq;
EXCEPTION
    WHEN lock_not_available THEN
        RAISE NOTICE 'B je bio blokiran od strane A (lock_timeout je istekao) — očekivano';
END;
$b1$;

-- pokušaj 2: strpljivo čekanje. A uskoro commituje, pa B dobija seq 2.
DO $b2$
DECLARE
    b_seq bigint;
BEGIN
    PERFORM set_config('lock_timeout', '15s', true);
    INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
    VALUES (
      '018f0000-0000-7000-8000-000000000381',
      '018f0000-0000-7000-8000-000000000382',
      1,
      now()
    )
    ON CONFLICT (channel_id) DO UPDATE
      SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
    RETURNING last_seq INTO b_seq;

    IF b_seq <> 2 THEN
        RAISE EXCEPTION 'B je posle A-ovog commit-a dobio seq %, a očekivan je 2', b_seq;
    END IF;

    INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
    VALUES (
      '018f0000-0000-7000-8000-000000000394',
      '018f0000-0000-7000-8000-000000000381',
      '018f0000-0000-7000-8000-000000000382',
      b_seq,
      '018f0000-0000-7000-8000-000000000384',
      '018f0000-0000-7000-8000-000000000395',
      'poruka B'
    );
END;
$b2$;

-- konačno stanje: dve poruke, seq 1 i 2, brojač na 2
DO $b3$
DECLARE
    msg_count integer;
    min_seq   bigint;
    max_seq   bigint;
    state_seq bigint;
BEGIN
    SELECT count(*), min(seq), max(seq) INTO msg_count, min_seq, max_seq
      FROM message.message WHERE channel_id = '018f0000-0000-7000-8000-000000000381';
    SELECT last_seq INTO state_seq
      FROM message.channel_state WHERE channel_id = '018f0000-0000-7000-8000-000000000381';

    IF msg_count <> 2 OR min_seq <> 1 OR max_seq <> 2 OR state_seq <> 2 THEN
        RAISE EXCEPTION 'konkurentna dodela: očekivano 2 poruke sa seq 1..2 i last_seq 2; dobijeno % poruka, seq %..%, last_seq %',
            msg_count, min_seq, max_seq, state_seq;
    END IF;

    RAISE NOTICE 'PASS: konkurentna dodela — B je čekao na bravi i dobio seq 2';
END;
$b3$;

COMMIT;
