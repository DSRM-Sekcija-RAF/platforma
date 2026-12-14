-- T19a · Blob, resurs i verzija resursa.
-- Izvor: docs/MVP_arhitektura.md §6.7 (file.blob, resource, resource_version)
--        i §6.13.
-- Šemu file pravi V1 iz T01; tabelu folder pravi V4 iz T17a.
--
-- Tri tabele razdvajaju sadržaj (blob), materijal (resource) i istoriju
-- izmena (resource_version):
--   * blob je content-addressable: isti sadržaj zauzima mesto jednom;
--   * resource pamti ime i tekuću verziju;
--   * resource_version vezuje resurs za blob uz redni broj.
--
-- resource i resource_version pokazuju jedno na drugo (ciklični FK):
--   resource.current_version_id → resource_version (resource_id, id)
--   resource_version.resource_id → resource (id)
-- Zato je resource_current_version_fk DEFERRABLE INITIALLY DEFERRED:
-- oba reda nastaju u istoj transakciji, a baza proverava tek na COMMIT.
--
-- guild_id je NOT NULL na resource i resource_version: bez toga bi
-- PostgreSQL preskočio složene FK-ove u kojima učestvuje (§6.13).
-- guild_id i created_by/uploaded_by nemaju FK: guild.guild i users.profile
-- su u drugim šemama, a moduli nemaju FK preko granice šeme.

CREATE TABLE file.blob (
  sha256      bytea NOT NULL,
  size_bytes  bigint NOT NULL,
  storage_key text NOT NULL,

  CONSTRAINT blob_pk PRIMARY KEY (sha256)
);

CREATE TABLE file.resource (
  id                 uuid NOT NULL,
  guild_id           uuid NOT NULL,
  name               text NOT NULL,
  current_version_id uuid,
  created_by         uuid NOT NULL,

  CONSTRAINT resource_pk PRIMARY KEY (id),

  -- Cilj za složeni FK iz folder_item (V6) i resource_version:
  -- par (guild_id, id) mora biti jedinstven.
  CONSTRAINT resource_guild_id_uq UNIQUE (guild_id, id)
);

CREATE TABLE file.resource_version (
  id            uuid NOT NULL,
  resource_id   uuid NOT NULL,
  guild_id      uuid NOT NULL,
  number        int NOT NULL,
  blob_sha256   bytea NOT NULL,
  size_bytes    bigint NOT NULL,
  mime_type     text NOT NULL,
  original_name text NOT NULL,
  uploaded_by   uuid NOT NULL,

  CONSTRAINT resource_version_pk PRIMARY KEY (id),

  -- Cilj za deferred FK sa resource: par (resource_id, id) jedinstven.
  CONSTRAINT resource_version_resource_id_uq UNIQUE (resource_id, id),

  -- Redni broj verzije jedinstven unutar resursa.
  CONSTRAINT resource_version_number_uq UNIQUE (resource_id, number),

  -- Verzija pripada postojećem resursu.
  CONSTRAINT resource_version_resource_fk FOREIGN KEY (resource_id)
    REFERENCES file.resource (id),

  -- Verzija pokazuje na postojeći blob.
  CONSTRAINT resource_version_blob_fk FOREIGN KEY (blob_sha256)
    REFERENCES file.blob (sha256)
);

-- Deferred FK: tekuća verzija mora biti verzija OVOG resursa.
-- Dodaje se posle resource_version, jer referencira njen UNIQUE.
ALTER TABLE file.resource
  ADD CONSTRAINT resource_current_version_fk
    FOREIGN KEY (id, current_version_id)
    REFERENCES file.resource_version (resource_id, id)
    DEFERRABLE INITIALLY DEFERRED;
