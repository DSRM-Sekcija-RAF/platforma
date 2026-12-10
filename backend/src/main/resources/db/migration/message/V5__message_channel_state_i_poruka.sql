-- T12a · Redosled poruka po kanalu i zaštita od duplog upisa.
-- Izvor: docs/MVP_arhitektura.md §6.6 (message.channel_state, message.message)
-- i §7.3 (dodela seq); odluke 15–19.
-- Šemu message pravi V1 iz T01; ova migracija dodaje samo tabele.
--
-- Redosled čuva baza, ne aplikacija:
--   * channel_state_po_kanalu: jedan brojač (last_seq) po kanalu; dodeła seq
--     ide upsertom iz §7.3, čiji DO UPDATE zaključava red do commit-a, pa
--     dve transakcije ne mogu dobiti isti broj;
--   * message_channel_seq_uq: u kanalu nema dve poruke sa istim seq;
--   * message_author_client_uq: ponovljeno slanje iste poruke (isti par
--     autor + client_id) pada, pa retry posle mrežnog kvara ne duplira poruku.
-- Napomena: client_id bira klijent za svaku novu poruku; jedinstvenost je
-- po paru (author_id, client_id), ne po samom client_id (odluka 19).
-- Obrisana poruka ostaje kao red sa praznim body (odluka 15), da seq ne bi
-- imao rupe; revision raste pri izmeni i brisanju (odluka 46, koristi T13a).
--
-- guild_id, author_id i deleted_by nemaju FK: guild.guild i users.profile su
-- u drugim šemama, a moduli nemaju FK preko granice šeme (odluka 5, §10.1).
-- Integritet ka tim modulima čuva redosled provera pod bravom u transakciji
-- slanja (§7.2). FK message_channel_fk je unutar šeme message i zbog njega
-- poruka ne može postojati bez brojača kanala.

CREATE TABLE message.channel_state (
  channel_id      uuid NOT NULL,
  guild_id        uuid NOT NULL,
  last_seq        bigint NOT NULL,
  last_message_at timestamptz,

  CONSTRAINT channel_state_pk PRIMARY KEY (channel_id)
);

CREATE TABLE message.message (
  id         uuid NOT NULL,
  channel_id uuid NOT NULL,
  guild_id   uuid NOT NULL,
  seq        bigint NOT NULL,
  author_id  uuid NOT NULL,
  client_id  uuid NOT NULL,
  body       text NOT NULL,
  edited_at  timestamptz,
  deleted_at timestamptz,
  deleted_by uuid,
  revision   bigint NOT NULL DEFAULT 0,

  CONSTRAINT message_pk PRIMARY KEY (id),

  -- Poruka bez brojača kanala ne sme da postoji (unutar šeme message).
  CONSTRAINT message_channel_fk FOREIGN KEY (channel_id)
    REFERENCES message.channel_state (channel_id),

  -- Redni broj je jedinstven u kanalu: istorija i nadoknada se čitaju po njemu.
  CONSTRAINT message_channel_seq_uq UNIQUE (channel_id, seq),

  -- Idempotentnost slanja: isti autor ne upisuje istu poruku dvaput.
  CONSTRAINT message_author_client_uq UNIQUE (author_id, client_id)
);
