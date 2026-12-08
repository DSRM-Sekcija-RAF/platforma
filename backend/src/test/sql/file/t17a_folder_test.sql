-- T17a · Zaštititi pripadnost foldera zajednici
-- Izvor: docs/MVP_arhitektura.md §6.7 (file.folder) i §6.13.
--
-- Test proverava da baza sama (ograničenjima, bez aplikacije) garantuje:
--   * u istom roditelju (i na vrhu) nema dva foldera istog imena;
--   * roditelj foldera pripada istoj zajednici kao i folder;
--   * svaki folder ima zajednicu (guild_id NOT NULL), inače bi se FK preskočio.
--
-- Svaki scenario koristi sopstvene, nasumične guild_id vrednosti, pa
-- scenariji ne utiču jedni na druge. Ishod svakog scenarija upisuje se u
-- privremenu tabelu; na kraju se ispisuje pregled, a skript se završava
-- greškom ako bilo koji scenario nije prošao.
--
-- Pokretanje iz korena repoa (potreban kontejner sa PostgreSQL-om 18):
--   docker run --name dsrm-t17a -e POSTGRES_PASSWORD=lokalni-test -p 5433:5432 -d postgres:18
--   bash backend/src/test/sql/file/run-t17a.sh
-- Izlazni kod 0 znači da je svih šest scenarija prošlo.
--
-- Skice: svaka zajednica (guild) je poseban koren, folder „na vrhu” nema
-- roditelja (parent_id = NULL). ✓ = baza prihvata upis, ✗ = odbija ga.
--
-- Koje pravilo iz V4__folder.sql štiti koji scenario:
--   pravilo                                               odbija   mora da pusti
--   folder_name_uq: UNIQUE NULLS NOT DISTINCT
--                   (guild_id, parent_id, name)            2        1, 5
--   folder_parent_fk: FK (guild_id, parent_id)
--                     -> folder (guild_id, id)             4        3
--   guild_id NOT NULL (bez njega se FK iznad preskače)     6        1, 3, 5
-- Prihvaćeni scenariji dokazuju da pravila nisu prestroga, odbijeni da nisu
-- preslaba.
--
-- Van obima T17a: provera ciklusa, API, dozvole i brisanje foldera (T17);
-- tabela folder_item (T19a) i dodavanje materijala u folder (T22).

\set ON_ERROR_STOP 1
SET client_min_messages = warning;

CREATE TEMP TABLE t17a_result (
  nr       int PRIMARY KEY,
  scenario text NOT NULL,
  passed   boolean NOT NULL,
  detail   text NOT NULL
);

-- Scenario 1: isto ime na vrhu u dve RAZLIČITE zajednice -> prolazi.
--
--   Zajednica A (g1)              Zajednica B (g2)
--   └── Predavanja    ✓           └── Predavanja    ✓
--
-- Ključevi (g1, NULL, Predavanja) i (g2, NULL, Predavanja) su različiti:
-- svaka zajednica ima sopstveno stablo.
DO $$
DECLARE
  g1 uuid := gen_random_uuid();
  g2 uuid := gen_random_uuid();
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (gen_random_uuid(), g1, NULL, 'Predavanja', gen_random_uuid());
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (gen_random_uuid(), g2, NULL, 'Predavanja', gen_random_uuid());
  INSERT INTO t17a_result VALUES (1, 'isto ime na vrhu, dve zajednice -> prihvaćeno', true, 'oba upisa uspela');
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t17a_result VALUES (1, 'isto ime na vrhu, dve zajednice -> prihvaćeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 2: isto ime na vrhu u ISTOJ zajednici -> odbijeno na folder_name_uq.
--
--   Zajednica A (g)
--   ├── Predavanja    ✓   (prvi upis)
--   └── Predavanja    ✗   (drugi upis -> unique_violation, folder_name_uq)
--
-- Oba ključa su (g, NULL, Predavanja). Običan UNIQUE smatra da je
-- NULL ≠ NULL i pustio bi duplikat na vrhu; zato NULLS NOT DISTINCT.
DO $$
DECLARE
  g uuid := gen_random_uuid();
  c text;
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (gen_random_uuid(), g, NULL, 'Predavanja', gen_random_uuid());
  BEGIN
    INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
    VALUES (gen_random_uuid(), g, NULL, 'Predavanja', gen_random_uuid());
    INSERT INTO t17a_result VALUES (2, 'isto ime na vrhu, ista zajednica -> odbijeno', false,
      'drugi folder istog imena je prihvaćen');
  EXCEPTION WHEN unique_violation THEN
    GET STACKED DIAGNOSTICS c = CONSTRAINT_NAME;
    INSERT INTO t17a_result VALUES (2, 'isto ime na vrhu, ista zajednica -> odbijeno', c = 'folder_name_uq',
      format('unique_violation na %s (očekivano folder_name_uq)', c));
  END;
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t17a_result VALUES (2, 'isto ime na vrhu, ista zajednica -> odbijeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 3: podfolder čiji je roditelj iz ISTE zajednice -> prolazi.
--
--   Zajednica A (g)
--   └── Sesije            ✓
--       └── Sesija 1      ✓   (parent = Sesije, ista zajednica)
--
-- Par (g, Sesije) postoji, jer Sesije pripada zajednici g.
DO $$
DECLARE
  g uuid := gen_random_uuid();
  parent uuid := gen_random_uuid();
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (parent, g, NULL, 'Sesije', gen_random_uuid());
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (gen_random_uuid(), g, parent, 'Sesija 1', gen_random_uuid());
  INSERT INTO t17a_result VALUES (3, 'podfolder, roditelj iz iste zajednice -> prihvaćeno', true, 'ugnježđivanje uspelo');
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t17a_result VALUES (3, 'podfolder, roditelj iz iste zajednice -> prihvaćeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 4: podfolder čiji je roditelj iz DRUGE zajednice -> odbijeno na folder_parent_fk.
--
--   Zajednica A (g1)              Zajednica B (g2)
--   └── Sesije    ✓
--         ▲
--         └────── parent ──────── Uljez   ✗  (foreign_key_violation, folder_parent_fk)
--
-- Uljez je u g2, a roditelj bi mu bio folder iz g1. Par (g2, Sesije) ne
-- postoji, pa baza odbija upis. Običan FK parent_id -> id proverio bi samo
-- da Sesije postoji i pustio bi upis.
DO $$
DECLARE
  g1 uuid := gen_random_uuid();
  g2 uuid := gen_random_uuid();
  parent uuid := gen_random_uuid();
  c text;
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (parent, g1, NULL, 'Sesije', gen_random_uuid());
  BEGIN
    INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
    VALUES (gen_random_uuid(), g2, parent, 'Uljez', gen_random_uuid());
    INSERT INTO t17a_result VALUES (4, 'podfolder, roditelj iz druge zajednice -> odbijeno', false,
      'podfolder sa roditeljem iz druge zajednice je prihvaćen');
  EXCEPTION WHEN foreign_key_violation THEN
    GET STACKED DIAGNOSTICS c = CONSTRAINT_NAME;
    INSERT INTO t17a_result VALUES (4, 'podfolder, roditelj iz druge zajednice -> odbijeno', c = 'folder_parent_fk',
      format('foreign_key_violation na %s (očekivano folder_parent_fk)', c));
  END;
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t17a_result VALUES (4, 'podfolder, roditelj iz druge zajednice -> odbijeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 5: isto ime u RAZLIČITIM roditeljima iste zajednice -> prolazi.
--
--   Zajednica A (g)
--   ├── Sesija 1          ✓
--   │   └── Slajdovi      ✓   ključ (g, Sesija 1, Slajdovi)
--   └── Sesija 2          ✓
--       └── Slajdovi      ✓   ključ (g, Sesija 2, Slajdovi)
--
-- Štiti od prestrogog ograničenja, npr. UNIQUE (guild_id, name).
DO $$
DECLARE
  g uuid := gen_random_uuid();
  p1 uuid := gen_random_uuid();
  p2 uuid := gen_random_uuid();
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (p1, g, NULL, 'Sesija 1', gen_random_uuid());
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (p2, g, NULL, 'Sesija 2', gen_random_uuid());
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (gen_random_uuid(), g, p1, 'Slajdovi', gen_random_uuid());
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (gen_random_uuid(), g, p2, 'Slajdovi', gen_random_uuid());
  INSERT INTO t17a_result VALUES (5, 'isto ime u različitim roditeljima -> prihvaćeno', true, 'oba upisa uspela');
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t17a_result VALUES (5, 'isto ime u različitim roditeljima -> prihvaćeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Scenario 6: folder bez zajednice (guild_id = NULL) -> odbijeno na NOT NULL.
--
--   Zajednica A (g)               (bez zajednice, guild_id = NULL)
--   └── Sesije    ✓
--         ▲
--         └────── parent ──────── Bez zajednice   ✗  (not_null_violation, guild_id)
--
-- Bez NOT NULL bi složeni FK bio zaobiđen: PostgreSQL ne proverava FK u kome
-- je neka kolona prazna, pa bi folder mogao imati roditelja iz bilo koje
-- zajednice (§6.13).
DO $$
DECLARE
  g uuid := gen_random_uuid();
  parent uuid := gen_random_uuid();
  col text;
BEGIN
  INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
  VALUES (parent, g, NULL, 'Sesije', gen_random_uuid());
  BEGIN
    INSERT INTO file.folder (id, guild_id, parent_id, name, created_by)
    VALUES (gen_random_uuid(), NULL, parent, 'Bez zajednice', gen_random_uuid());
    INSERT INTO t17a_result VALUES (6, 'folder bez zajednice (guild_id NULL) -> odbijeno', false,
      'folder bez zajednice je prihvaćen');
  EXCEPTION WHEN not_null_violation THEN
    GET STACKED DIAGNOSTICS col = COLUMN_NAME;
    INSERT INTO t17a_result VALUES (6, 'folder bez zajednice (guild_id NULL) -> odbijeno', col = 'guild_id',
      format('not_null_violation na koloni %s (očekivano guild_id)', col));
  END;
EXCEPTION WHEN OTHERS THEN
  INSERT INTO t17a_result VALUES (6, 'folder bez zajednice (guild_id NULL) -> odbijeno', false,
    format('neočekivana greška %s: %s', SQLSTATE, SQLERRM));
END $$;

-- Pregled i konačan ishod.
\pset footer off
SELECT nr AS "#", scenario, CASE WHEN passed THEN 'PROŠLO' ELSE 'PALO' END AS ishod, detail AS detalj
FROM t17a_result ORDER BY nr;

DO $$
DECLARE
  failed int;
  total int;
BEGIN
  SELECT count(*) FILTER (WHERE NOT passed), count(*) INTO failed, total FROM t17a_result;
  IF total <> 6 THEN
    RAISE EXCEPTION 'T17a: izvršeno % od 6 scenarija', total;
  END IF;
  IF failed > 0 THEN
    RAISE EXCEPTION 'T17a: palo % od 6 scenarija', failed;
  END IF;
END $$;

-- Do ove linije se stiže samo ako gornji blok nije prijavio grešku (ON_ERROR_STOP).
\echo 'T17a: svih 6 scenarija prošlo'
