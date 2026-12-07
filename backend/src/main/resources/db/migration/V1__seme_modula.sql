-- T01: prazne šeme modula (MVP_arhitektura §3.3). Tabele dodaju tiketi koji ih koriste.
-- V1 je rezervisana za šeme; migracije modula idu u db/migration/<šema>/ (§4.4).
CREATE SCHEMA IF NOT EXISTS auth;
CREATE SCHEMA IF NOT EXISTS users;
CREATE SCHEMA IF NOT EXISTS guild;
CREATE SCHEMA IF NOT EXISTS message;
CREATE SCHEMA IF NOT EXISTS file;
CREATE SCHEMA IF NOT EXISTS platform;
