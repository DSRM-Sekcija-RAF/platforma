-- T04 (#18), MVP_arhitektura §5.3 i §5.5: Flyway ovo izvrši posle migracija pri svakom startu,
-- pre nego što registar događaja ponovo pošalje nezavršene redove.
--
-- Pri startu biblioteka označi svaki nezavršen red kao RESUBMITTED, a redove koji su već RESUBMITTED
-- preskače. Ako aplikacija stane pre nego što ih obradi, oni bi zauvek ostali neisporučeni. Zato se
-- pre ponovnog slanja vraćaju u FAILED.
--
-- Bezbedno je samo dok radi jedna instanca (§5.5). Sa više instanci (§13) ovaj korak se uklanja,
-- zajedno sa spring.modulith.events.republish-outstanding-events-on-restart.
--
-- Ime ima opis posle afterMigrate__ jer Flyway odbija start ako dva foldera imaju istu skriptu
-- (Found more than 1 SQL callback script called afterMigrate!); skripte sa različitim opisom rade sve.
--
-- Flyway ovo izvrši i kad migrira samo do ranije verzije (npr. testovi sa target), pa tabela tada još
-- ne postoji i korak se preskače.
DO $$
BEGIN
  IF to_regclass('platform.event_publication') IS NOT NULL THEN
    UPDATE platform.event_publication SET status = 'FAILED' WHERE status = 'RESUBMITTED';
  END IF;
END
$$;
