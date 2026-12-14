-- T19a · Materijal u folderu (folder_item).
-- Izvor: docs/MVP_arhitektura.md §6.7 (file.folder_item) i §6.13.
-- Zavisi od V4__folder.sql (T17a) i V7__blob_resource.sql (T19a).
--
-- Posebna tabela umesto kolone folder_id na resursu: isti resurs može
-- biti u više foldera, a fajl poslat samo u razgovoru nije ni u jednom.
--
-- Jedan guild_id učestvuje u OBA složena FK-a:
--   (guild_id, folder_id) → folder (guild_id, id)
--   (guild_id, resource_id) → resource (guild_id, id)
-- Time baza garantuje da su folder i resurs iz ISTE zajednice (§6.13).
--
-- guild_id je NOT NULL: bez toga bi PostgreSQL preskočio oba FK-a.

CREATE TABLE file.folder_item (
  folder_id   uuid NOT NULL,
  resource_id uuid NOT NULL,
  guild_id    uuid NOT NULL,
  added_by    uuid NOT NULL,
  added_at    timestamptz NOT NULL,

  CONSTRAINT folder_item_pk PRIMARY KEY (folder_id, resource_id),

  -- Folder mora biti iz iste zajednice.
  CONSTRAINT folder_item_folder_fk FOREIGN KEY (guild_id, folder_id)
    REFERENCES file.folder (guild_id, id),

  -- Resurs mora biti iz iste zajednice.
  CONSTRAINT folder_item_resource_fk FOREIGN KEY (guild_id, resource_id)
    REFERENCES file.resource (guild_id, id)
);
