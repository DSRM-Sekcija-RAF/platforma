# T17a · Testovi pripadnosti foldera zajednici

Samostalna provera migracije `file.folder`
(`backend/src/main/resources/db/migration/file/V4__folder.sql`) nad stvarnim
PostgreSQL-om 18. Pravila su iz [arhitekture, §6.7 i §6.13](../../../../../docs/MVP_arhitektura.md#67-šema-file-folderi-resursi-sadržaj-otpremanje).

| Fajl | Namena |
|---|---|
| `t17a_folder_test.sql` | šest scenarija; svaki proverava ishod i, za odbijen upis, tačno ograničenje koje ga odbija |
| `run-t17a.sh` | pravi praznu bazu `t17a_test`, šemu `file`, primenjuje migraciju i pokreće test |

## Pokretanje

```sh
docker run --name dsrm-t17a -e POSTGRES_PASSWORD=lokalni-test -p 5433:5432 -d postgres:18   # samo prvi put
bash backend/src/test/sql/file/run-t17a.sh
```

Izlazni kod `0` znači da je svih šest scenarija prošlo. Za drugi kontejner:
`CONTAINER=ime bash backend/src/test/sql/file/run-t17a.sh`.

## Scenariji

Svaka zajednica (guild) je poseban koren. Folder „na vrhu” nema roditelja
(`parent_id = NULL`). ✓ znači da baza prihvata upis, ✗ da ga odbija.

### 1. Isto ime na vrhu u dve različite zajednice → prihvaćeno

```text
Zajednica A (g1)              Zajednica B (g2)
└── Predavanja    ✓           └── Predavanja    ✓
```

Ključevi `(g1, NULL, Predavanja)` i `(g2, NULL, Predavanja)` su različiti.
Svaka zajednica ima sopstveno stablo.

### 2. Isto ime na vrhu u istoj zajednici → odbijeno

```text
Zajednica A (g)
├── Predavanja    ✓   (prvi upis)
└── Predavanja    ✗   (drugi upis → unique_violation, folder_name_uq)
```

Oba ključa su `(g, NULL, Predavanja)`. Običan `UNIQUE` smatra da je
`NULL ≠ NULL` i pustio bi duplikat na vrhu, zato je potreban
`NULLS NOT DISTINCT`.

### 3. Podfolder sa roditeljem iz iste zajednice → prihvaćeno

```text
Zajednica A (g)
└── Sesije            ✓
    └── Sesija 1      ✓   (parent = Sesije, ista zajednica)
```

Par `(g, Sesije)` postoji, jer Sesije pripada zajednici `g`.

### 4. Podfolder sa roditeljem iz druge zajednice → odbijeno

```text
Zajednica A (g1)              Zajednica B (g2)
└── Sesije    ✓
      ▲
      └────── parent ──────── Uljez   ✗  (foreign_key_violation, folder_parent_fk)
```

Uljez je u `g2`, a roditelj bi mu bio folder iz `g1`. Par `(g2, Sesije)` ne
postoji, pa baza odbija upis. Običan FK `parent_id → id` proverio bi samo da
Sesije postoji i pustio bi upis. Tek složeni FK `(guild_id, parent_id)`
proverava i zajednicu.

### 5. Isto ime u različitim roditeljima iste zajednice → prihvaćeno

```text
Zajednica A (g)
├── Sesija 1          ✓
│   └── Slajdovi      ✓   ključ (g, Sesija 1, Slajdovi)
└── Sesija 2          ✓
    └── Slajdovi      ✓   ključ (g, Sesija 2, Slajdovi)
```

Isto ime je dozvoljeno pod različitim roditeljima. Scenario štiti od
prestrogog ograničenja, npr. `UNIQUE (guild_id, name)`.

### 6. Folder bez zajednice → odbijeno

```text
Zajednica A (g)               (bez zajednice, guild_id = NULL)
└── Sesije    ✓
      ▲
      └────── parent ──────── Bez zajednice   ✗  (not_null_violation, guild_id)
```

PostgreSQL ne proverava složeni FK ako je neka njegova kolona prazna. Bez
`NOT NULL` na `guild_id` ovaj upis bi zaobišao `folder_parent_fk` i folder
bi mogao imati roditelja iz bilo koje zajednice (§6.13). Scenario čuva
`NOT NULL` od slučajnog uklanjanja.

## Koje pravilo štiti koji scenario

| Pravilo u migraciji | Odbija | Mora da pusti |
|---|---|---|
| `UNIQUE NULLS NOT DISTINCT (guild_id, parent_id, name)` — `folder_name_uq` | 2 | 1, 5 |
| `FK (guild_id, parent_id) → folder (guild_id, id)` — `folder_parent_fk`, uz `UNIQUE (guild_id, id)` | 4 | 3 |
| `guild_id NOT NULL` (bez njega se FK iznad preskače) | 6 | 1, 3, 5 |

Prihvaćeni scenariji (1, 3, 5) dokazuju da pravila nisu prestroga, a odbijeni
(2, 4, 6) da nisu preslaba.

## Van obima T17a

Provera ciklusa (folder kao sopstveni potomak), API, dozvole i brisanje
foldera pripadaju T17. Tabelu `folder_item` (materijal u folderu) dodaje
T19a, a korisničku radnju dodavanja u folder T22.
