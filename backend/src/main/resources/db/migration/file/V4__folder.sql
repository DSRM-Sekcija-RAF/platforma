-- T17a · Folderi zajednice: roditelj iz iste zajednice, jedinstveno ime u roditelju.
-- Izvor: docs/MVP_arhitektura.md §6.7 (file.folder) i §6.13.
-- Šemu file pravi V1 iz T01; ova migracija dodaje samo tabelu.
--
-- Stablo je lista susedstva: svaki folder pamti roditelja (parent_id),
-- folder na vrhu ima parent_id = NULL. Pravila čuva baza, ne aplikacija:
--   * folder_parent_fk: roditelj pripada istoj zajednici kao i folder;
--   * folder_name_uq: u istom roditelju (i na vrhu) nema dva ista imena.
-- Provera ciklusa, autorizacija i operacije nad folderima pripadaju T17.
-- guild_id i created_by nemaju FK: guild.guild i users.profile su u drugim
-- šemama, a moduli nemaju FK preko granice šeme.

CREATE TABLE file.folder (
  id         uuid NOT NULL,
  guild_id   uuid NOT NULL,
  parent_id  uuid,
  name       text NOT NULL,
  created_by uuid NOT NULL,

  CONSTRAINT folder_pk PRIMARY KEY (id),

  -- Cilj za složeni FK ispod: par (guild_id, id) mora biti jedinstven
  -- da bi na njega mogao da pokazuje strani ključ.
  CONSTRAINT folder_guild_id_uq UNIQUE (guild_id, id),

  -- Roditelj se traži kao par (guild_id, parent_id). Folder iz druge
  -- zajednice ne daje takav par, pa je upis odbijen. Za parent_id = NULL
  -- (folder na vrhu) FK se ne proverava (MATCH SIMPLE).
  CONSTRAINT folder_parent_fk FOREIGN KEY (guild_id, parent_id)
    REFERENCES file.folder (guild_id, id),

  -- NULLS NOT DISTINCT: na vrhu je parent_id NULL, a dva NULL se ovde
  -- smatraju jednakim, pa ni na vrhu nema dva foldera istog imena.
  CONSTRAINT folder_name_uq UNIQUE NULLS NOT DISTINCT (guild_id, parent_id, name)
);
