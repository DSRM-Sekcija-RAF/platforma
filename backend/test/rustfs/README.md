# T05a — provera sposobnosti RustFS skladišta (issue #19)

Izvršiva, samostalna provera da RustFS (referentno skladište, odluka 56) podržava
ono što ugovor `BlobStore` pretpostavlja (U1–U9, MVP arhitektura §3.4) i tok iz §7.4.
Ovo NIJE implementacija adaptera — to je T05. Rezultati ovde hrane ugovorne testove T05.

## Verzija skladišta koja je ispitana

| Šta | Vrednost |
|---|---|
| Slika | `rustfs/rustfs:latest` |
| **Digest** | `sha256:ee717072290bec9b11abfc0365f8310b00df1cd9b3639943edae47bdef05044a` |
| **Verzija koju server izveštava** | `rustfs 1.0.6` (build 2026-11-15 22:03:33 UTC, profile: release) |
| Kreiranje slike | 2026-11-15T23:41:59Z |
| AWS SDK (test klijent) | `software.amazon.awssdk:s3:2.29.29` |
| Kotlin / JDK testova | 2.3.21 / 21 (Gradle toolchain) |

> Napomena: compose u s3-prokol-primer koristi tag `:latest`. Za T05 preporučiti
> prikivanje na konkretan tag/digest iz tabele iznad.

## Način pokretanja RustFS-a

Bez ikakve izmene u s3-prokol-primer — koristi se njegov postojeći stack:

```sh
cd <klon-s3-prokol-primer>     # npr. C:\Users\x\s3-drive-demo
docker compose up -d           # RustFS na localhost:9000 (konzola :9001)
```

Za zasebnu instancu sa istom verzijom i javnim testnim kredencijalima, iz drugog terminala pokreni:

```sh
docker run --rm -p 127.0.0.1:9000:9000 \
  -e RUSTFS_ACCESS_KEY=s3demo -e RUSTFS_SECRET_KEY=s3demo-secret-key \
  rustfs/rustfs@sha256:ee717072290bec9b11abfc0365f8310b00df1cd9b3639943edae47bdef05044a
```

## Kako ponoviti testove

Iz korena repozitorijuma `platforma` (Bash; Docker mora raditi, RustFS biti upaljen):

```sh
cd backend/test/rustfs
bash gradlew test --rerun  # potreban je JDK 21; Windows PowerShell: .\gradlew.bat test --rerun
```

Jedan ciklus: `bash gradlew test --tests 'rs.raf.dsrm.t05a.C1C2_PutIT'`.

Env varijable (podrazumevane su javni demo par `s3demo` / `s3demo-secret-key`,
objavljen u **README-u** s3-prokol-primer, korak 4 — prijava na RustFS konzolu;
napomena pregleda: `.env.example` tog repozitorijuma ima samo placeholder-e):

| Varijable | Podrazumevano | Značenje |
|---|---|---|
| `T05A_S3_ENDPOINT` | `http://localhost:9000` | adresa RustFS-a |
| `T05A_ACCESS_KEY` / `T05A_SECRET_KEY` | `s3demo` / `s3demo-secret-key` | kredencijali |
| `T05A_BUCKET` | `t05a-provera` | probni bucket (test ga sam pravi) |

## Rezultat — matrica ugovora U1–U9 (stvarni ishodi, 2026-12-08)

| Sposobnost | Ishod | Dokaz (test) |
|---|---|---|
| U1 ključevi sa prefiksima | **potvrđeno** | rad sa `staging/`, `verify/`, `files/` kroz sve testove (path-style) |
| U2 presigned PUT sa uvezanom veličinom i tipom | **potvrđeno** | C1-1: PUT tačne veličine → `200`; **C2-1: pogrešna veličina → odbijena sa `403`**, objekat nije ostavljen |
| U3 presigned GET sa zaglavljima | **potvrđeno** | C3-1: `Content-Disposition: attachment; filename="predavanje-05.pdf"`, `Content-Type: application/pdf`, bajtovi identični |
| U4 atomičan upis, stat posle upisa | **potvrđeno: read-after-write; atomičnost za ugovorne testove T05** | C1-1: `headObject` odmah posle PUT vidi veličinu i tip (ceo objekat odjednom); C0-2: nepostojeći ključ = `NoSuchKey`/404 (tipizirana NotFound). Nalaz drugog pregleda: sama atomičnost (poluupisani objekat nikad vidljiv) ovom probom se ne može lako vežbati — pokriva je ugovorni test T05 |
| U5 stat/open/copy/delete sa servera | **potvrđeno** | C4-1: `CopyObject` staging→verify; C0-3: delete nepostojećeg nije greška; **C0-4: delete postojećeg uklanja objekat** (dodato po nalazu pregleda br. 1; `open` — čitanje toka — vežba T05 nad adapterom) |
| U6 istek po prefiksu (1 dan) | **POTVRĐENO u celosti** (API + stvarno brisanje, praćenje 09–11.12.) | C6-1: pravila prihvaćena i čitana nazad; praćenje kanara: objekti se brišu **nakon isteka narednog (sledećeg) dana** — vidi „Praćenje isteka" |
| U7 poseban blob domen + nosniff | — van obima probe | infrastruktura proxy-ja → T26a |
| U8 CORS za domen aplikacije | **potvrđeno, sa uočenom sitnicom** | C5-1: pravilo prihvaćeno i čitano nazad; C5-3a: kompletan preflight → `200` + `ACAO/ACAM/ACAH`; C5-3b: PUT sa Origin → `200` + `ACAO`. Nalaz u odeljku „Nalazi" |
| U9 zdravlje i tipizirane greške | **potvrđeno: health + NotFound; `StorageFull`/`StorageUnavailable` za T05** | C0 (health, NoSuchKey, idempotentno brisanje, brisanje postojećeg). Nalaz pregleda br. 2: `StorageFull`/`StorageUnavailable` (503/507, §9.3) nisu vežbani — zahtevaju kvotu/pun disk, pokriva se ugovornim testovima T05 |

**Puna regresija: 13/13 testova prolazi** (`./gradlew test --rerun`, 2026-12-08).
Posle nezavisnog pregleda i ispravki (dodat C0-4, asertacije u C5-3): **14/14
prolazi** (`./gradlew test --rerun`, 2026-12-09, lokalna RustFS 1.0.6 instanca,
isti digest `sha256:ee7170…`; dokaz: `build/test-results/test/TEST-*.xml`).

## Praćenje isteka (U6) — POTVRĐENO (praćenje 09–11.12.2026.)

- Pravila: `staging/` i `verify/`, istek posle 1 dan, status Enabled.
- Kanari (tag `proba=t05a-istek`): 10 parova upisano 09.12. (12:17–16:48Z),
  zajedno sa radnim objektima testova pod istim prefiksima.
- **Zaključak: objekti se brišu nakon isteka narednog (sledećeg) dana** — ne tačno
  posle 24 h i ne na sam dan isteka:
  - 16:05 UTC 10.12.: svi kanari i radni objekti još prisutni (prošlo je i
    preko 24 h od najstarijeg para) → brisanje „tačno posle 24 h" i „na dan
    isteka" su odbačeni;
  - 10:41 UTC 11.12.: pod `staging/` i `verify/` nema ničega od objekata
    kreiranih 09.12. — sve je obrisano u prozoru 16:05Z 10.12. – 10:41Z 11.12.
- **Selektivnost (kontrola nalaza):** objekat `files/68a97b33…` (van prefiksa
  iz pravila, bez isteka) **nije obrisan** — brisanje je izvršeno po prefiksima
  iz lifecycle pravila, ne ručno. Objekti kreirani istog dana nestaju zajedno,
  konzistentno sa dnevnim prolazom lifecycle-a na kraju sledećeg dana.
- **Posledica za platformu:** neisporučena otpremanja žive **do kraja narednog
  (sledećeg) dana**, ne tačno 24 h — važno za očekivanja §7.4; ugovor U6 se ne
  menja („1 dan" je parametar pravila).
- Procedura za ponavljanje: `s3 ls s3://t05a-provera/ --recursive` (aws-cli) ili
  **`./gradlew -q listaBucketa`** (alat iz ove probe, bez aws-cli). Rok kraći od
  1 dan nije moguć (nalaz 4 ispod). Bucket se briše na kraju tiketa (uz saglasnost).

## Nalazi (svaki sa uticajem na platformu)

1. **C2-1 · pogrešna veličina = `403` (odbijeno).** RustFS uvezuje `Content-Length`
   u SigV4 potpis i odbija neusaglašen body. Uticaj: U2 je zaista snažna garancija;
   `size_mismatch` provera nad `verify/` snimkom (§7.4) ostaje drugi sloj.
2. **C5-2 · preflight OPTIONS *bez* `Access-Control-Request-Headers` vraća `200`
   BEZ CORS zaglavlja** (ACAO prazno). Sa kompletnim preflight-om (C5-3a) RustFS
   vraća sva očekivana zaglavlja. Uticaj: pregledači šalju ACRH čim kod postavlja
   bilo koje zaglavlje (kao i demo), pa uobičajeni tokovi prolaze; ipak, platforma
   u T24 treba da proveri preflight kroz pravi pregledač za sve tipove fajlova.
   Ako se pojavi problem, proxy sa T26a može dodati zaglavlja.
3. **U6 vreme izvršavanja lifecycle pravila — razrešeno praćenjem (09–11.12.2026.)**:
   objekti se brišu **nakon isteka narednog (sledećeg) dana**, ne tačno posle 24 h
   i ne na sam dan isteka (detalji i merenja u „Praćenje isteka"). Ovo je bio i
   otvoren zapis iz HANDOFF-a s3-prokol-primer.
4. **Rok isteka ne može da se skrati na brže od 1 dana** (eksperiment 09.12.2026.).
   `PutBucketLifecycleConfiguration` sa `days=0` vraća **`400 — 'Days' for
   Expiration action must be a positive integer`** — strict AWS validacija.
   Uticaj: brzi eksperiment „da li i kad pravilo stvarno briše" nije moguć;
   stvarno vreme brisanja ostaje da se posmatra na kanarima ( praćenje u T05).

## Granica ove provere

Testovi koriste AWS SDK direktno — to je uloga budućeg `S3BlobStore` adaptera (T05).
Ništa u `backend/src` ili zajedničkom `build.gradle.kts` se ne menja ovim tiketom.
Probni bucket `t05a-provera` i njegovi objekti se brišu po završetku tiketa (uz saglasnost).
