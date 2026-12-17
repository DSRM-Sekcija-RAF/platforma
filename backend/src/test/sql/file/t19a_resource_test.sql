-- T19a · Povezati resurs, verziju i blob u šemi File
-- Izvor: docs/MVP_arhitektura.md §6.7 (file.blob, resource, resource_version,
--        folder_item) i §6.13.
--
-- Test proverava da baza sama (ograničenjima, bez aplikacije) garantuje:
--   * resurs i prva verzija nastaju u istoj transakciji (deferred FK);
--   * tekuća verzija pripada svom resursu, ne tuđem;
--   * dva resursa mogu deliti isti blob (content-addressable);
--   * verzija ne može pokazivati na nepostojeći blob;
--   * jedan resurs nema dve verzije istog broja;
--   * svaki resurs ima zajednicu (guild_id NOT NULL), inače bi se FK preskočio;
--   * folder_item vezuje folder i resurs iz iste zajednice;
--   * resurs iz druge zajednice ne može u folder;
--   * isti resurs može biti u više foldera, ali u istom folderu samo jednom;
--   * folder_item ima zajednicu (guild_id NOT NULL).
--
-- Svaki scenario koristi sopstvene, nasumične guild_id vrednosti, pa
-- scenariji ne utiču jedni na druge. Ishod svakog scenarija upisuje se u
-- privremenu tabelu; na kraju se ispisuje pregled, a skript se završava
-- greškom ako bilo koji scenario nije prošao.
--
-- Pokretanje iz korena repoa (potreban kontejner sa PostgreSQL-om 18):
--   docker run --name dsrm-t19a -e POSTGRES_PASSWORD=lokalni-test -p 5433:5432 -d postgres:18
--   bash backend/src/test/sql/file/run-t19a.sh
-- Izlazni kod 0 znači da je svih 11 scenarija prošlo.
--
-- Koje pravilo štiti koji scenario:
--   pravilo                                               odbija   mora da pusti
-- ─── resurs, verzija, blob ──────────────────────────────────────────────────
--   resource_current_version_fk: DEFERRABLE FK
--     (id, current_version_id) -> (resource_id, id)        2        1
--   resource_version_blob_fk: FK blob_sha256 -> blob       4        3
--   resource_version_number_uq: UNIQUE
--     (resource_id, number)                                 5        1
--   resource.guild_id NOT NULL                              6        1, 3
-- ─── folder_item (odvojeno) ─────────────────────────────────────────────────
--   folder_item_folder_fk + folder_item_resource_fk:
--     oba koriste isti guild_id                             8        7, 9
--   folder_item_pk: PK (folder_id, resource_id)            10       9
--   folder_item.guild_id NOT NULL                           11       7, 9
--
-- Prihvaćeni scenariji dokazuju da pravila nisu prestroga, odbijeni da nisu
-- preslaba.
--
-- Van obima T19a: otpremanje i finalizacija (T18a, T19), čišćenje bloba
-- bez referenci (T20a), dodavanje materijala u folder kao korisnička
-- radnja (T22).

\set ON_ERROR_STOP 1
SET client_min_messages = warning;

CREATE TEMP TABLE t19a_result (
  nr       int PRIMARY KEY,
  scenario text NOT NULL,
  passed   boolean NOT NULL,
  detail   text NOT NULL
);

-- ═══════════════════════════════════════════════════════════════════════
-- Blok 1: resource + resource_version + blob
-- ═══════════════════════════════════════════════════════════════════════

-- Scenario 1: resurs i prva verzija u istoj transakciji -> prolazi.
--
--   file.blob        file.resource        file.resource_version
--   ┌────────┐       ┌──────────────┐     ┌──────────────────┐
--   │ sha=B1 │ <──── │ R1           │ ──> │ V1               │
--   └────────┘   FK  │ current = V1 │ FK  │ resource_id = R1 │
--                    └──────────────┘     └──────────────────┘
--                          ▲ deferred FK        │ FK
--                          └────────────────────┘
--
-- resource pokazuje na resource_version (current_version_id), a
-- resource_version pokazuje nazad na resource (resource_id). Deferred FK
-- dozvoljava oba INSERT-a unutar jedne transakcije; provera je na COMMIT.
DO $$
DECLARE
  g  uuid := gen_random_uuid();
  r1 uuid := gen_random_uuid();
  v1 uuid := gen_random_uuid();
  b1 bytea := gen_random_uuid()::text::bytea;
BEGIN
  BEGIN
    INSERT INTO file.blob (sha256, size_bytes, storage_key)
    VALUES (b1, 1024, 'files/test-blob-1');

    INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
    VALUES (r1, g, 'Skripta.pdf', v1, gen_random_uuid());

    INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
    VALUES (v1, r1, g, 1, b1, 1024, 'application/pdf', 'Skripta.pdf', gen_random_uuid());

    -- COMMIT implicitno na kraju bloka; deferred FK se proverava tu.
    INSERT INTO t19a_result VALUES (1,
      'resurs i prva verzija u istoj transakciji -> prihvaćeno', true,
      'deferred FK dozvolio ciklični upis');
  EXCEPTION WHEN OTHERS THEN
    INSERT INTO t19a_result VALUES (1,
      'resurs i prva verzija u istoj transakciji -> prihvaćeno', false,
      format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
  END;
END $$;

-- Scenario 2: COMMIT sa current_version_id verzije DRUGOG resursa -> pada.
--
--   file.resource          file.resource_version
--   ┌──────────────┐       ┌──────────────────┐
--   │ R1           │ ────> │ V1               │
--   │ current = V1 │  OK   │ resource_id = R1 │
--   └──────────────┘       └──────────────────┘
--   ┌──────────────┐       ┌──────────────────┐
--   │ R2           │ ──╳─> │ V1               │  resource_current_version_fk:
--   │ current = V1 │       │ resource_id = R1 │  V1.resource_id = R1 ≠ R2
--   └──────────────┘       └──────────────────┘
--
-- R2 tvrdi da mu je tekuća verzija V1, ali V1 pripada R1. Deferred FK
-- to hvata tek na COMMIT, jer se unutar transakcije ne proverava.
-- SET CONSTRAINTS … IMMEDIATE forsira proveru unutar PL/pgSQL bloka,
-- gde je EXCEPTION handler može uhvatiti.
DO $$
DECLARE
  g  uuid := gen_random_uuid();
  r1 uuid := gen_random_uuid();
  r2 uuid := gen_random_uuid();
  v1 uuid := gen_random_uuid();
  v2 uuid := gen_random_uuid();
  b1 bytea := gen_random_uuid()::text::bytea;
  c text;
BEGIN
  -- Priprema: blob i ispravan resurs R1 sa verzijom V1.
  INSERT INTO file.blob (sha256, size_bytes, storage_key)
  VALUES (b1, 512, 'files/test-blob-2');

  INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
  VALUES (r1, g, 'Resurs-A.pdf', v1, gen_random_uuid());

  INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
  VALUES (v1, r1, g, 1, b1, 512, 'application/pdf', 'Resurs-A.pdf', gen_random_uuid());

  -- Sačuvaj R1 ispravno, pa pokušaj R2 u novoj (pod)transakciji.
  BEGIN
    -- R2 traži da mu tekuća verzija bude V1, ali V1 pripada R1.
    INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
    VALUES (r2, g, 'Resurs-B.pdf', v1, gen_random_uuid());

    INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
    VALUES (v2, r2, g, 1, b1, 512, 'application/pdf', 'Resurs-B.pdf', gen_random_uuid());

    -- Forsiramo proveru deferred FK-a dok smo još unutar EXCEPTION bloka;
    -- inače bi provera pala tek na COMMIT, van dosega handlera.
    SET CONSTRAINTS file.resource_current_version_fk IMMEDIATE;

    INSERT INTO t19a_result VALUES (2,
      'current_version_id tuđe verzije -> odbijeno na COMMIT', false,
      'resurs sa tuđom tekućom verzijom je prihvaćen');
  EXCEPTION WHEN foreign_key_violation THEN
    GET STACKED DIAGNOSTICS c = CONSTRAINT_NAME;
    INSERT INTO t19a_result VALUES (2,
      'current_version_id tuđe verzije -> odbijeno na COMMIT', c = 'resource_current_version_fk',
      format('foreign_key_violation na %s (očekivano resource_current_version_fk)', c));
  END;
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t19a_result VALUES (2,
    'current_version_id tuđe verzije -> odbijeno na COMMIT', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 3: dva resursa dele isti blob -> prolazi.
--
--   file.blob        file.resource / resource_version
--   ┌────────┐       ┌────┐   ┌────┐
--   │ sha=B1 │ <──── │ R1 │   │ R2 │
--   │        │ <──── │    │   │    │
--   └────────┘       └────┘   └────┘
--
-- Isti PDF otpremljen dva puta zauzima mesto jednom. Oba resursa pokazuju
-- na isti blob, svaki kroz svoju verziju.
DO $$
DECLARE
  g  uuid := gen_random_uuid();
  r1 uuid := gen_random_uuid();
  r2 uuid := gen_random_uuid();
  v1 uuid := gen_random_uuid();
  v2 uuid := gen_random_uuid();
  b1 bytea := gen_random_uuid()::text::bytea;
BEGIN
  INSERT INTO file.blob (sha256, size_bytes, storage_key)
  VALUES (b1, 2048, 'files/shared-blob');

  INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
  VALUES (r1, g, 'Kopija-1.pdf', v1, gen_random_uuid());
  INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
  VALUES (v1, r1, g, 1, b1, 2048, 'application/pdf', 'Kopija-1.pdf', gen_random_uuid());

  INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
  VALUES (r2, g, 'Kopija-2.pdf', v2, gen_random_uuid());
  INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
  VALUES (v2, r2, g, 1, b1, 2048, 'application/pdf', 'Kopija-2.pdf', gen_random_uuid());

  INSERT INTO t19a_result VALUES (3,
    'dva resursa dele isti blob -> prihvaćeno', true,
    'oba resursa pokazuju na isti sha256');
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t19a_result VALUES (3,
    'dva resursa dele isti blob -> prihvaćeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 4: verzija sa nepostojećim blobom -> odbijeno na resource_version_blob_fk.
--
--   file.blob        file.resource        file.resource_version
--   (prazno)         ┌──────────────┐     ┌──────────────────┐
--                    │ R1           │     │ V1               │
--                    │ current=NULL │     │ blob_sha256=???  │──╳── nepostojeći blob
--                    └──────────────┘     └──────────────────┘
--
-- Verzija pokazuje na sha256 koji ne postoji u file.blob tabeli.
-- R1 ima current_version_id = NULL jer scenario testira blob FK,
-- ne deferred FK (sa v1 bi ostala viseća referenca).
DO $$
DECLARE
  g  uuid := gen_random_uuid();
  r1 uuid := gen_random_uuid();
  v1 uuid := gen_random_uuid();
  fake_sha bytea := gen_random_uuid()::text::bytea;
  c text;
BEGIN
  -- current_version_id = NULL: ovaj scenario testira blob FK, ne deferred FK.
  -- Sa v1 bi ostala viseća referenca kad v1 padne na blob FK.
  INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
  VALUES (r1, g, 'Fantom.pdf', NULL, gen_random_uuid());

  BEGIN
    INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
    VALUES (v1, r1, g, 1, fake_sha, 100, 'application/pdf', 'Fantom.pdf', gen_random_uuid());

    INSERT INTO t19a_result VALUES (4,
      'verzija sa nepostojećim blobom -> odbijeno', false,
      'verzija sa nepostojećim blobom je prihvaćena');
  EXCEPTION WHEN foreign_key_violation THEN
    GET STACKED DIAGNOSTICS c = CONSTRAINT_NAME;
    INSERT INTO t19a_result VALUES (4,
      'verzija sa nepostojećim blobom -> odbijeno', c = 'resource_version_blob_fk',
      format('foreign_key_violation na %s (očekivano resource_version_blob_fk)', c));
  END;
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t19a_result VALUES (4,
    'verzija sa nepostojećim blobom -> odbijeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 5: duplikat broja verzije za isti resurs -> odbijeno na resource_version_number_uq.
--
--   file.resource          file.resource_version
--   ┌──────────────┐       ┌──────────────────┐
--   │ R1           │ ────> │ V1, number = 1   │  ✓  (prvi upis)
--   │ current = V1 │       ├──────────────────┤
--   └──────────────┘       │ V2, number = 1   │  ✗  resource_version_number_uq
--                          └──────────────────┘
--
-- Resurs R1 već ima verziju broj 1; pokušaj upisa druge verzije sa istim
-- brojem pada na UNIQUE (resource_id, number).
DO $$
DECLARE
  g  uuid := gen_random_uuid();
  r1 uuid := gen_random_uuid();
  v1 uuid := gen_random_uuid();
  b1 bytea := gen_random_uuid()::text::bytea;
  b2 bytea := gen_random_uuid()::text::bytea;
  c text;
BEGIN
  INSERT INTO file.blob (sha256, size_bytes, storage_key)
  VALUES (b1, 100, 'files/blob-5a'), (b2, 200, 'files/blob-5b');

  INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
  VALUES (r1, g, 'Zadatak.pdf', v1, gen_random_uuid());
  INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
  VALUES (v1, r1, g, 1, b1, 100, 'application/pdf', 'Zadatak.pdf', gen_random_uuid());

  BEGIN
    INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
    VALUES (gen_random_uuid(), r1, g, 1, b2, 200, 'application/pdf', 'Zadatak-v2.pdf', gen_random_uuid());

    INSERT INTO t19a_result VALUES (5,
      'duplikat broja verzije -> odbijeno', false,
      'druga verzija istog broja je prihvaćena');
  EXCEPTION WHEN unique_violation THEN
    GET STACKED DIAGNOSTICS c = CONSTRAINT_NAME;
    INSERT INTO t19a_result VALUES (5,
      'duplikat broja verzije -> odbijeno', c = 'resource_version_number_uq',
      format('unique_violation na %s (očekivano resource_version_number_uq)', c));
  END;
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t19a_result VALUES (5,
    'duplikat broja verzije -> odbijeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 6: resurs bez guild_id (NULL) -> odbijeno na NOT NULL.
--
--   file.resource
--   ┌────────────────┐
--   │ guild_id = NULL│  ✗  not_null_violation
--   │ Bez zajednice  │
--   └────────────────┘
--
-- Bez NOT NULL bi složeni FK (guild_id, id) na resource bio zaobiđen:
-- PostgreSQL ne proverava FK u kome je neka kolona prazna (§6.13).
DO $$
DECLARE
  col text;
BEGIN
  BEGIN
    INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
    VALUES (gen_random_uuid(), NULL, 'Bez zajednice.pdf', NULL, gen_random_uuid());

    INSERT INTO t19a_result VALUES (6,
      'resurs bez guild_id -> odbijeno', false,
      'resurs bez zajednice je prihvaćen');
  EXCEPTION WHEN not_null_violation THEN
    GET STACKED DIAGNOSTICS col = COLUMN_NAME;
    INSERT INTO t19a_result VALUES (6,
      'resurs bez guild_id -> odbijeno', col = 'guild_id',
      format('not_null_violation na koloni %s (očekivano guild_id)', col));
  END;
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t19a_result VALUES (6,
    'resurs bez guild_id -> odbijeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- ═══════════════════════════════════════════════════════════════════════
-- Blok 2: folder_item (odvojeno, po zahtevu roadmap-a)
-- ═══════════════════════════════════════════════════════════════════════

-- Scenario 7: materijal u folderu iste zajednice -> prolazi.
--
--   Zajednica A (g)
--   file.folder          file.folder_item       file.resource
--   ┌──────────┐         ┌──────────────┐       ┌──────────┐
--   │ Sesije   │ <────── │ guild_id = g  │ ────> │ R1       │
--   │ guild = g│    FK   │ folder = F1   │  FK   │ guild = g│
--   └──────────┘         │ resource = R1 │       └──────────┘
--                        └──────────────┘
--
-- Oba složena FK-a nalaze par: (g, F1) u folder i (g, R1) u resource.
DO $$
DECLARE
  g  uuid := gen_random_uuid();
  f1 uuid := gen_random_uuid();
  r1 uuid := gen_random_uuid();
  v1 uuid := gen_random_uuid();
  b1 bytea := gen_random_uuid()::text::bytea;
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (f1, g, NULL, 'Sesije', gen_random_uuid());

  INSERT INTO file.blob (sha256, size_bytes, storage_key)
  VALUES (b1, 300, 'files/blob-7');
  INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
  VALUES (r1, g, 'Slajdovi.pdf', v1, gen_random_uuid());
  INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
  VALUES (v1, r1, g, 1, b1, 300, 'application/pdf', 'Slajdovi.pdf', gen_random_uuid());

  INSERT INTO file.folder_item (folder_id, resource_id, guild_id, added_by, added_at)
  VALUES (f1, r1, g, gen_random_uuid(), now());

  INSERT INTO t19a_result VALUES (7,
    'materijal u folderu iste zajednice -> prihvaćeno', true,
    'oba složena FK-a zadovoljena');
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t19a_result VALUES (7,
    'materijal u folderu iste zajednice -> prihvaćeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 8: resurs iz DRUGE zajednice u folder -> odbijeno na folder_item FK.
--
--   Zajednica A (g1)                    Zajednica B (g2)
--   file.folder                         file.resource
--   ┌──────────┐                        ┌──────────┐
--   │ Sesije   │   folder_item          │ R1       │
--   │ guild=g1 │   guild_id = g1  ──╳─> │ guild=g2 │
--   └──────────┘   (g1, R1) ne          └──────────┘
--                   postoji u resource
--
-- folder_item.guild_id mora da odgovara i folderu i resursu. Ako folder
-- i resurs nisu iz iste zajednice, jedan od dva FK-a će pasti.
DO $$
DECLARE
  g1 uuid := gen_random_uuid();
  g2 uuid := gen_random_uuid();
  f1 uuid := gen_random_uuid();
  r1 uuid := gen_random_uuid();
  v1 uuid := gen_random_uuid();
  b1 bytea := gen_random_uuid()::text::bytea;
  c text;
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (f1, g1, NULL, 'Sesije', gen_random_uuid());

  INSERT INTO file.blob (sha256, size_bytes, storage_key)
  VALUES (b1, 400, 'files/blob-8');
  INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
  VALUES (r1, g2, 'Uljez.pdf', v1, gen_random_uuid());
  INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
  VALUES (v1, r1, g2, 1, b1, 400, 'application/pdf', 'Uljez.pdf', gen_random_uuid());

  BEGIN
    -- guild_id = g1 (zajednica foldera). Par (g1, R1) ne postoji u resource,
    -- jer R1 pripada g2.
    INSERT INTO file.folder_item (folder_id, resource_id, guild_id, added_by, added_at)
    VALUES (f1, r1, g1, gen_random_uuid(), now());

    INSERT INTO t19a_result VALUES (8,
      'resurs iz druge zajednice u folder -> odbijeno', false,
      'folder_item sa resursom iz druge zajednice je prihvaćen');
  EXCEPTION WHEN foreign_key_violation THEN
    GET STACKED DIAGNOSTICS c = CONSTRAINT_NAME;
    INSERT INTO t19a_result VALUES (8,
      'resurs iz druge zajednice u folder -> odbijeno',
      c = 'folder_item_resource_fk',
      format('foreign_key_violation na %s (očekivano folder_item_resource_fk)', c));
  END;
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t19a_result VALUES (8,
    'resurs iz druge zajednice u folder -> odbijeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 9: isti resurs u DVA različita foldera -> prolazi.
--
--   Zajednica A (g)
--   file.folder                file.resource
--   ┌──────────┐               ┌──────────┐
--   │ Sesija 1 │ ── item ───> │ R1       │
--   └──────────┘               │          │
--   ┌──────────┐               │          │
--   │ Sesija 2 │ ── item ───> │          │
--   └──────────┘               └──────────┘
--
-- PK je (folder_id, resource_id), pa isti resurs u dva foldera ima dva
-- različita ključa. Posebna tabela folder_item (umesto FK na resursu)
-- omogućava da resurs bude u više foldera (§6.7).
DO $$
DECLARE
  g  uuid := gen_random_uuid();
  f1 uuid := gen_random_uuid();
  f2 uuid := gen_random_uuid();
  r1 uuid := gen_random_uuid();
  v1 uuid := gen_random_uuid();
  b1 bytea := gen_random_uuid()::text::bytea;
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (f1, g, NULL, 'Sesija 1', gen_random_uuid()),
         (f2, g, NULL, 'Sesija 2', gen_random_uuid());

  INSERT INTO file.blob (sha256, size_bytes, storage_key)
  VALUES (b1, 500, 'files/blob-9');
  INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
  VALUES (r1, g, 'Zajednički.pdf', v1, gen_random_uuid());
  INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
  VALUES (v1, r1, g, 1, b1, 500, 'application/pdf', 'Zajednički.pdf', gen_random_uuid());

  INSERT INTO file.folder_item (folder_id, resource_id, guild_id, added_by, added_at)
  VALUES (f1, r1, g, gen_random_uuid(), now());
  INSERT INTO file.folder_item (folder_id, resource_id, guild_id, added_by, added_at)
  VALUES (f2, r1, g, gen_random_uuid(), now());

  INSERT INTO t19a_result VALUES (9,
    'isti resurs u dva foldera -> prihvaćeno', true,
    'PK (folder_id, resource_id) dozvolio oba upisa');
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t19a_result VALUES (9,
    'isti resurs u dva foldera -> prihvaćeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 10: isti resurs u ISTOM folderu dva puta -> odbijeno na folder_item_pk.
--
--   Zajednica A (g)
--   file.folder          file.folder_item        file.resource
--   ┌──────────┐         ┌───────────────┐       ┌──────────┐
--   │ Sesije   │ <────── │ (F1, R1) #1   │ ────> │ R1       │  ✓
--   │          │ <──╳─── │ (F1, R1) #2   │ ────> │          │  ✗  folder_item_pk
--   └──────────┘         └───────────────┘       └──────────┘
--
-- Oba upisa imaju isti ključ (F1, R1). PK sprečava duplikat.
DO $$
DECLARE
  g  uuid := gen_random_uuid();
  f1 uuid := gen_random_uuid();
  r1 uuid := gen_random_uuid();
  v1 uuid := gen_random_uuid();
  b1 bytea := gen_random_uuid()::text::bytea;
  c text;
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (f1, g, NULL, 'Sesije', gen_random_uuid());

  INSERT INTO file.blob (sha256, size_bytes, storage_key)
  VALUES (b1, 600, 'files/blob-10');
  INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
  VALUES (r1, g, 'Duplikat.pdf', v1, gen_random_uuid());
  INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
  VALUES (v1, r1, g, 1, b1, 600, 'application/pdf', 'Duplikat.pdf', gen_random_uuid());

  INSERT INTO file.folder_item (folder_id, resource_id, guild_id, added_by, added_at)
  VALUES (f1, r1, g, gen_random_uuid(), now());

  BEGIN
    INSERT INTO file.folder_item (folder_id, resource_id, guild_id, added_by, added_at)
    VALUES (f1, r1, g, gen_random_uuid(), now());

    INSERT INTO t19a_result VALUES (10,
      'isti resurs u istom folderu dva puta -> odbijeno', false,
      'duplikat folder_item je prihvaćen');
  EXCEPTION WHEN unique_violation THEN
    GET STACKED DIAGNOSTICS c = CONSTRAINT_NAME;
    INSERT INTO t19a_result VALUES (10,
      'isti resurs u istom folderu dva puta -> odbijeno', c = 'folder_item_pk',
      format('unique_violation na %s (očekivano folder_item_pk)', c));
  END;
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t19a_result VALUES (10,
    'isti resurs u istom folderu dva puta -> odbijeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 11: folder_item bez guild_id (NULL) -> odbijeno na NOT NULL.
--
--   file.folder_item
--   ┌────────────────┐
--   │ guild_id = NULL│  ✗  not_null_violation
--   │ folder  = F1   │
--   │ resource = R1  │
--   └────────────────┘
--
-- Bez NOT NULL bi oba složena FK-a u folder_item bila zaobiđena:
-- PostgreSQL ne proverava FK u kome je neka kolona prazna (§6.13).
DO $$
DECLARE
  g  uuid := gen_random_uuid();
  f1 uuid := gen_random_uuid();
  r1 uuid := gen_random_uuid();
  v1 uuid := gen_random_uuid();
  b1 bytea := gen_random_uuid()::text::bytea;
  col text;
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (f1, g, NULL, 'Sesije', gen_random_uuid());

  INSERT INTO file.blob (sha256, size_bytes, storage_key)
  VALUES (b1, 700, 'files/blob-11');
  INSERT INTO file.resource (id, guild_id, name, current_version_id, created_by)
  VALUES (r1, g, 'Fajl.pdf', v1, gen_random_uuid());
  INSERT INTO file.resource_version (id, resource_id, guild_id, number, blob_sha256, size_bytes, mime_type, original_name, uploaded_by)
  VALUES (v1, r1, g, 1, b1, 700, 'application/pdf', 'Fajl.pdf', gen_random_uuid());

  BEGIN
    INSERT INTO file.folder_item (folder_id, resource_id, guild_id, added_by, added_at)
    VALUES (f1, r1, NULL, gen_random_uuid(), now());

    INSERT INTO t19a_result VALUES (11,
      'folder_item bez guild_id -> odbijeno', false,
      'folder_item bez zajednice je prihvaćen');
  EXCEPTION WHEN not_null_violation THEN
    GET STACKED DIAGNOSTICS col = COLUMN_NAME;
    INSERT INTO t19a_result VALUES (11,
      'folder_item bez guild_id -> odbijeno', col = 'guild_id',
      format('not_null_violation na koloni %s (očekivano guild_id)', col));
  END;
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t19a_result VALUES (11,
    'folder_item bez guild_id -> odbijeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Pregled i konačan ishod.
\pset footer off
SELECT nr AS "#", scenario, CASE WHEN passed THEN 'PROŠLO' ELSE 'PALO' END AS ishod, detail AS detalj
FROM t19a_result ORDER BY nr;

DO $$
DECLARE
  failed int;
  total int;
BEGIN
  SELECT count(*) FILTER (WHERE NOT passed), count(*) INTO failed, total FROM t19a_result;
  IF total <> 11 THEN
    RAISE EXCEPTION 'T19a: izvršeno % od 11 scenarija', total;
  END IF;
  IF failed > 0 THEN
    RAISE EXCEPTION 'T19a: palo % od 11 scenarija', failed;
  END IF;
END $$;

-- Do ove linije se stiže samo ako gornji blok nije prijavio grešku (ON_ERROR_STOP).
\echo 'T19a: svih 11 scenarija prošlo'
