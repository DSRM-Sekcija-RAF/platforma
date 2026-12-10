-- T12a scenario 3, sesija A: uzima seq 1 i drži bravu reda channel_state
-- do commit-a. Pokreće je t12a.sh uporedo sa t12a_konkurentno_b.sql.
-- Koordinacija preko $T12A_DIR (fajl a_locked signalizira B da je brava uzeta).
-- Scenario: MVP_arhitektura §7.3, §10.1; issue #32.

\set ON_ERROR_STOP on
BEGIN;

-- pripremljen kanal: brojač postoji sa last_seq = 0 (putanja channel.created)
INSERT INTO message.channel_state (channel_id, guild_id, last_seq)
VALUES (
  '018f0000-0000-7000-8000-000000000381',
  '018f0000-0000-7000-8000-000000000382',
  0
);

-- slanje A: uzima seq 1 i zaključava red brojača do commit-a
INSERT INTO message.channel_state (channel_id, guild_id, last_seq, last_message_at)
VALUES (
  '018f0000-0000-7000-8000-000000000381',
  '018f0000-0000-7000-8000-000000000382',
  1,
  now()
)
ON CONFLICT (channel_id) DO UPDATE
  SET last_seq = message.channel_state.last_seq + 1, last_message_at = now()
RETURNING last_seq AS a_seq \gset

INSERT INTO message.message (id, channel_id, guild_id, seq, author_id, client_id, body)
VALUES (
  '018f0000-0000-7000-8000-000000000391',
  '018f0000-0000-7000-8000-000000000381',
  '018f0000-0000-7000-8000-000000000382',
  :a_seq,
  '018f0000-0000-7000-8000-000000000383',
  '018f0000-0000-7000-8000-000000000393',
  'poruka A'
);

-- signal B: brava je kod A; držimo je pg_sleep-om dok B ne pokuša
\! : > "$T12A_DIR/a_locked"
SELECT pg_sleep(1.5) AS a_drzi_bravu;
COMMIT;
