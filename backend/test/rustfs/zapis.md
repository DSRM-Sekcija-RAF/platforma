# T05a — implementacioni zapis (vodič za rad sa LLM-om, §4)

## Tiket i odeljci specifikacije
- Tiket: T05a (issue #19) „Proveriti direktan prenos na izabranoj verziji RustFS-a"; mesto B2.
- Izvor: MVP arhitektura §3.4 (ugovor U1–U9), §7.4 (tok otpremanja/preuzimanja), §10.1,
  odluke 10, 12, 39, 43, 48, 56; roadmap-mvp.md (T05a); lokalni-pocetak.md (red B2);
  prethodnica: s3-prokol-primer (HANDOFF §5.2 — otvoreno pitanje U6).

## Dogovoreni scenariji, granice i otvorena pitanja
- C0 · U9 zdravlje + tipizirane greške; C1 · U2 propisan PUT; C2 · U2 odbijanje
  pogrešne veličine; C3 · U3 GET sa imenom i tipom; C4 · U5 copy staging→verify +
  očuvanje snimka (odluka 48); C5 · U8 CORS; C6 · U6 istek po prefiksu.
- Granice: bez BlobStore adaptera i bez izmena u backend build-u (to je T05);
  U7 (blob domen + nosniff) van obima probe → T26a; stvarna RustFS instanca iz
  s3-prokol-primer, bez zajedničkog compose-a/.env u platformi.
- Otvoreno pre rada: da li RustFS podržava lifecycle (U6) i kada pravilo stvarno
  izvršava; koji kod vraća na pogrešnu veličinu (nije pretpostavljano).

## Red — komanda, test i stvarna poruka pada
- C0 prvo pokretanje: greška kompajlera (moja greška u kodu, ne nalaz):
  `e: ...C0_ZdravljeIT.kt:45:74 Unresolved reference 'errorCode'` → ispravljeno na
  `awsErrorDetails()?.errorCode()` (SDK v2). Ista kategorija: `rules`→`corsRules`,
  `Expiration`→`LifecycleExpiration`, interpolacija `$canari-id` u stringu.
- Nijedan test nije pao zbog ponašanja skladišta — pad bi bio nalaz; nalazi su
  dobijeni u C5-2/C5-3 (vidi dole) i dokumentovani umesto pada.

## Green — šta je promenjeno, komanda i stvarni rezultat
- Komanda: `JAVA_HOME=<JDK17+> ./gradlew test --tests 'rs.raf.dsrm.t05a.Cx…'` iz
  `backend/test/rustfs/`. Rezultati po ciklusu (sve PASSED, ishod u README matrici):
  - C0-1/2/3: bucket up; nepostojeći ključ → `NoSuchKey`/404; delete nepostojećeg ≠ greška.
  - C1-1: PUT tačne veličine → `200`; `headObject` odmah vidi `size` i `contentType`.
  - C2-1: **pogrešna veličina → `403`**, objekat nije ostavljen (stvarni odgovor bežen).
  - C3-1: GET → bajtovi identični; `Content-Disposition=[attachment; filename="predavanje-05.pdf"]`,
    `Content-Type=[application/pdf]`.
  - C4-1: copy staging→verify; prepis staging-a sa B; verify i dalje A
    (`verify=A (3ee67179afbd…)`, `staging=B (814c93fc8419…)`).
  - C5-1: PutBucketCors prihvaćen i čitan nazad (`origins=[http://localhost:8080]`).
  - C5-2: OPTIONS **bez** `Access-Control-Request-Headers` → `200` **bez** ACAO/ACAM (nalaz).
  - C5-3a: kompletan preflight → `200`, `ACAO=[http://localhost:8080]`,
    `ACAM=[PUT, GET, HEAD]`, `ACAH=[content-type]`; C5-3b: PUT sa Origin → `200` + `ACAO`.
  - C6-1: pravila nazad: `t05a-staging-istek prefix=staging/ days=1 Enabled`,
    `t05a-verify-istek prefix=verify/ days=1 Enabled` (U6 API postoji).
  - C6-2: **START provere isticanja 2026-12-08T13:03:06Z (UTC)**; kanari
    `staging/istek-db51380c-a275-443c-8ebf-cabcf6d80b0b` i `verify/istek-…` (tag proba=t05a-istek);
    očekivan rok ~2026-12-09T13:03Z.

## Refactor i regresija — komande i stvarni rezultati
- Refactor: pomoćne funkcije (presignPut/presignGet/httpPut/httpGet) izdvojene u
  `T05a.kt` posle C1–C2; nije menjano ponašanje.
- Regresija: `./gradlew test --rerun` — **13/13 PASSED** (2026-12-08).

## Integraciona provera — rizik, okruženje, komanda i ishod
- Rizik: samo-skladište ne dokazuje ceo tok §7.4 (nema baze, prava, slušaoca) —
  to je namera tiketa; integracija je T05 (Testcontainers + ugovorni testovi U1–U5, U9).
- Okruženje: Docker Desktop, kontejner `s3drive-rustfs` (RustFS 1.0.6,
  digest `sha256:ee717072…`), port 9000, probni bucket `t05a-provera`.

## Nalaz pregleda — mesto, ispravka i ishod ponovne provere
- Nezavisni pregled urađen 09.12.2026. (svež agent, prompt po vodiču §5) prema
  `origin/dev` (dda9108); nalazi i ispravke:
  1. **U5 `delete` postojećeg objekta nije vežban** (samo nepostojeći) → dodata
     C0-4 (upiši → delete → stat → NoSuchKey) u `C0_ZdravljeIT.kt`.
  2. **U9 precenjen u matrici** (`StorageFull`/`StorageUnavailable` nisu vežbani) →
     README matrica precizirana: „potvrđeno: health + NotFound; StorageFull/
     StorageUnavailable za T05".
  3. **Očekivani rok U6 verovatno pogrešan za pola dana** (S3 lifecycle briše u
     00:00 UTC na dan isteka) → napomena o semantici u README „Praćenje isteka".
     Eksperiment sa skraćenim rokom (`days=0`) pokušan 09.12.2026. i pobachen
     sa `400 — must be a positive integer` — nalaz 4 u README; varijabla
     `T05A_LIFECYCLE_DAYS` bila je privremena i skinuta je iz koda; komitovano
     ponašanje ostaje days=1 kao što je i bilo.
  4. **Pogrešna referenca izvora demo para** (`.env.example` ima placeholder-e;
     par je u README-u dema, korak 4) → ispravljena napomena u README (tabela
     varijabli) i komentar u `T05a.kt`.
  5. **Komentar „isto kao presignUpload" bio neprecizan** (demo postavlja samo
     contentType, proba dodatno uvezuje contentLength) → komentar razjašnjen u
     `T05a.kt`.
  6. **C5-2/C5-3 ne mogu pasti** (`assertTrue(true)`) → C5-3a/C5-3b sada asertuju
     poznati ishod (200 + ACAO sa dozvoljenim origin-om); C5-2 ostaje samo
     beleženje (otvoren nalaz za T24).
  7. **Drugi par kanara iz regresije 13:27Z van evidencije** → napomena u README
     praćenju (očekivati dva para sa tagom `proba=t05a-istek`).
- Ishod ponovne provere: puna regresija (14 testova: 13 prethodnih + C0-4)
  pokrenuta 09.12.2026. na lokalnoj RustFS 1.0.6 instanci (isti digest
  `sha256:ee7170…`) posle svih izmena iz pregleda — **14/14 PASSED, 0 padova**
  (dokaz: `build/test-results/test/TEST-*.xml`, 5 suitova: 4+2+2+3+3).
  Drugi nezavisni pregled (09.12., popodne) potvrdio je sve ispravke i 14/14
  dokaz; njegovi ispravni nalazi (broj bajtova u komentaru C2-1, zastale fraze
  u ovom zapisu, U4 matrica, ispis C6-2) ispravljeni su istog dana.

## Implementaciona odluka, razmatrana alternativa i razlog izbora
- Provera kao samostalni Kotlin/Gradle mini-projekat u `backend/test/rustfs/`
  (alternativa: testovi u `backend/src/test` — odbačeno jer bi unosilo AWS SDK i
  zahtev za živim RustFS-om u zajednički build kolega; alternativa: Python skripta —
  odbačena jer tim piše testove u Kotlinu). Verzija RustFS-a zabeležena tagom + digestom
  jer demo compose koristi `:latest`; T05 preporučiti prikivanje taga.

## Problem, uzrok i ponovljivo rešenje
- Problemi tokom rada bili su greške kompajlera (pogrešna imena SDK API-ja) i
  Docker engine ugašen pre početka (sva kontejneri Exited 255). Rešenje: startovati
  Docker Desktop (`%LOCALAPPDATA%\Programs\DockerDesktop\Docker Desktop.exe`), pa
  `docker start s3drive-postgres s3drive-rustfs s3drive-backend`.

## Link ka usvojenoj promeni dizajna, ako je primenljivo
- Nije potrebna: nijedna sposobnost iz ugovora nije nedostajala; nalazi su
  dokumentovani u README-u (C5-2 preflight; U6 vreme izvršavanja u praćenju).

## Dodatak — ishod praćenja U6 i sudbina privremenog alata (praćenje rađeno 09–11.12.2026. na T05a instanci; dokumentovano na grani T05, napravljenoj 14.12.2026. od dev-a)

- **U6 je potvrđen u celosti praćenjem kanara** (10 parova, upisani 09.12.
  12:17–16:48Z, tag `proba=t05a-istek`):
  - 16:05 UTC 10.12.: svi kanari i radni objekti pod `staging/`/`verify/` još
    prisutni → brisanje „tačno posle 24 h" i „na dan isteka" odbačeni;
  - 10:41 UTC 11.12.: sve pod `staging/`/`verify/` kreirano 09.12. obrisano
    (prozor brisanja: 16:05Z 10.12. – 10:41Z 11.12.).
  **Zaključak: objekti se brišu nakon isteka narednog (sledećeg) dana**, ne tačno
  posle 24 h i ne na sam dan isteka — posledica: neisporučena otpremanja žive
  **do kraja narednog (sledećeg) dana**, ne tačno 24 h (važno za §7.4); ugovor
  U6 se ne menja („1 dan" je parametar pravila).
- **Selektivnost:** objekat `files/68a97b33…` (van prefiksa iz pravila) nije
  obrisan — brisanje je po prefiksima iz lifecycle pravila, ne ručno čišćenje.
- **Odluka o privremenom alatu C6b** (obrazloženo odstupanje od nalaza drugog
  pregleda, koji je predložio brisanje): listing bucket-a ostaje trajno u probe,
  ali **ne kao test nego kao Gradle task** — `./gradlew -q listaBucketa`
  (`ListaBucketa.kt`, `main` nad istim env varijablama kao testovi). Razlog:
  `@Test` koji ne asertuje ništa lažno uvećava regresioni brojač (14/14 mora da
  znači „14 ugovornih provera, 0 padova"), a sposobnost „izlistaj bucket bez
  aws-cli" je potvrđena kao korisna za praćenje U6 i dijagnostiku (T05).
  `C6b_PrivremenaListaIT.kt` više ne postoji na grani (bio je samo nekomitovan).
- Pokretanje alata verifikovano: 11.12. (posle brisanja: 1 objekat pod `files/`,
  0 kanara — očekivano); ponovljeno 14.12. posle nove pune regresije (ponovo su
  pokrenuti testovi i svih 14/14 je prošlo) — task ispravno izlistava stanje
  bucket-a (nov par kanara + radni objekti testova; svaka regresija pravi po
  jedan par, vidi README „Praćenje isteka").
