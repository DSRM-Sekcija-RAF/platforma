-- T04 · Tabela registra trajnih događaja (outbox).
-- Izvor: docs/MVP_arhitektura.md §5.2–§5.5; struktura „v2” iz Spring Modulith 2.1.1
-- (spring-modulith-events-jdbc, schema-postgresql.sql), samo u šemi platform.
--
-- Strukturu određuje biblioteka (§5.4): ona upisuje i čita ove kolone, pa se
-- ovde ne dodaju CHECK nad status ni druge kolone. Šemu platform pravi V1 (T01).
-- Biblioteka sama ne pravi tabelu (spring.modulith.events.jdbc.schema-initialization.enabled=false).
--
-- Indeksi su isti kao u biblioteci: po serialized_event (uz listener_id) biblioteka
-- nalazi red koji označava kao završen ili briše, a po completion_date nezavršene redove.

CREATE TABLE platform.event_publication (
  id                     uuid        NOT NULL,
  listener_id            text        NOT NULL,
  event_type             text        NOT NULL,
  serialized_event       text        NOT NULL,
  publication_date       timestamptz NOT NULL,
  completion_date        timestamptz,
  status                 text,
  completion_attempts    int,
  last_resubmission_date timestamptz,

  CONSTRAINT event_publication_pk PRIMARY KEY (id)
);

CREATE INDEX event_publication_serialized_event_hash_idx
  ON platform.event_publication USING hash (serialized_event);

CREATE INDEX event_publication_by_completion_date_idx
  ON platform.event_publication (completion_date);
