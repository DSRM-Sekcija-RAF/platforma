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

Za reprodukciju iste verzije: `docker run -p 9000:9000 rustfs/rustfs@sha256:ee717072290bec9b11abfc0365f8310b00df1cd9b3639943edae47bdef05044a`
(uz env varijable `RUSTFS_ACCESS_KEY`/`RUSTFS_SECRET_KEY` iz `.env` primera).

## Kako ponoviti testove

Iz korena repozitorijuma `platforma` (Bash; Docker mora raditi, RustFS biti upaljen):

```sh
cd backend/test/rustfs
JAVA_HOME=<JDK 17+> ./gradlew test --rerun      # npr. JAVA_HOME=C:/Users/x/.jdks/corretto-21.0.9
```

Jedan ciklus: `./gradlew test --tests 'rs.raf.dsrm.t05a.C1C2_PutIT'`.

Env varijable (podrazumevane su javni demo par iz s3-prokol-primer):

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
| U4 atomičan upis, stat posle upisa | **potvrđeno** | C1-1: `headObject` odmah posle PUT vidi veličinu i tip; C0-2: nepostojeći ključ = `NoSuchKey`/404 (tipizirana NotFound) |
| U5 stat/open/copy/delete sa servera | **potvrđeno** | C4-1: `CopyObject` staging→verify; C0-3: delete nepostojećeg nije greška |
| U6 istek po prefiksu (1 dan) | **potvrđeno da API postoji; vreme izvršavanja u praćenju** | C6-1: `PutBucketLifecycleConfiguration` prihvaćeno, pravila čitana nazad (`staging/`, `verify/`, days=1, Enabled). Vidi „Praćenje isteka" |
| U7 poseban blob domen + nosniff | — van obima probe | infrastruktura proxy-ja → T26a |
| U8 CORS za domen aplikacije | **potvrđeno, sa uočenom sitnicom** | C5-1: pravilo prihvaćeno i čitano nazad; C5-3a: kompletan preflight → `200` + `ACAO/ACAM/ACAH`; C5-3b: PUT sa Origin → `200` + `ACAO`. Nalaz u odeljku „Nalazi" |
| U9 zdravlje i tipizirane greške | **potvrđeno** | C0 (health, NoSuchKey, idempotentno brisanje) |

**Puna regresija: 13/13 testova prolazi** (`./gradlew test --rerun`, 2026-12-08).

## Praćenje isteka (U6) — nastavlja se u T05

- **START provere: 2026-12-08T13:03:06Z (UTC)**
- Pravila: `staging/` i `verify/`, istek posle 1 dan, status Enabled.
- Kanari (tag `proba=t05a-istek`): `staging/istek-db51380c-a275-443c-8ebf-cabcf6d80b0b`
  i `verify/istek-db51380c-a275-443c-8ebf-cabcf6d80b0b`.
- Očekivani rok brisanja: ~**2026-12-09T13:03Z**.
- Procedura za nastavak u T05: `s3 ls s3://t05a-provera/ --recursive` (aws-cli) —
  ako kanara više nema posle roka, zabeležiti tačno vreme uklanjanja i da li je
  brisanje pokrenuto u roku / jednom dnevno / pri zahtevu.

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
3. **U6 vreme izvršavanja lifecycle pravila** još nije poznato (rok 1 dan) —
   kanari postavljeni, praćenje u T05 (ovo je bio i otvoren zapis iz HANDOFF-a
   s3-prokol-primer).

## Granica ove provere

Testovi koriste AWS SDK direktno — to je uloga budućeg `S3BlobStore` adaptera (T05).
Ništa u `backend/src` ili zajedničkom `build.gradle.kts` se ne menja ovim tiketom.
Probni bucket `t05a-provera` i njegovi objekti se brišu po završetku tiketa (uz saglasnost).
