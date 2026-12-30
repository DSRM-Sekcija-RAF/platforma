# Automatske provere (CI)

Uvedene u T03 ([#17](https://github.com/DSRM-Sekcija-RAF/platforma/issues/17)). GitHub Actions (workflow `CI`, [`.github/workflows/ci.yml`](../.github/workflows/ci.yml)) se pokreće na svakom PR-u prema `dev` i na PR-u izdanja prema `main`: pri otvaranju, pri svakom novom push-u i pri ponovnom otvaranju PR-a. Proverava predloženi rezultat spajanja sa ciljnom granom (`refs/pull/<broj>/merge`), a ne samo granu PR-a. Promena ciljne grane već otvorenog PR-a ne pokreće provere: posle nje zatvori PR i ponovo ga otvori.

## Poslovi

Na kartici **Checks** očekuju se svi poslovi iz tabele:

| Posao | Šta pokreće | Lokalna komanda |
|---|---|---|
| `backend` | `./gradlew test` u `backend/`: sve backend testove, uključujući [arhitektonske provere](../backend/README.md#arhitektonske-provere). Pre toga `./gradlew test --test-dry-run` daje spisak test klasa koje Gradle pronalazi, bez izvršavanja. Posle testova proverava JUnit izveštaje: izvršen je bar jedan test, nijedan nije preskočen ni pao, i postoji izveštaj za svaku pronađenu klasu i za svih pet skupova arhitektonskih provera. | `cd backend && ./gradlew test --rerun` |
| `frontend` | u `frontend/`: `npm ci`, `vitest list --filesOnly` (spisak test fajlova koje Vitest pronalazi, bez izvršavanja), `npm test` (uz JUnit izveštaj i istu proveru izveštaja, sa izveštajem za svaki pronađeni fajl), pa `npm run build` (provera tipova i build) | `cd frontend && npm ci && npm test && npm run build` |
| `rustfs-t05a` | Pokreće samostalne T05a testove nad izolovanim RustFS-om 1.0.6. Proverava JUnit izveštaje pet obaveznih skupova i svih skupova koje Gradle pronađe. Dugotrajno posmatranje stvarnog isteka objekta prati T05. | Uz pokrenutu testnu instancu i JDK 21, u `backend/test/rustfs/` pokreni `bash gradlew test --rerun`. [Podesi RustFS](../backend/test/rustfs/README.md). |
| `sql-t06a` | samostalni SQL testovi T06a, [`backend/src/test/sql/t06a/t06a.sh`](../backend/src/test/sql/t06a/t06a.sh), nad praznim PostgreSQL-om 18 na portu `55439` | vidi [backend uputstvo](../backend/README.md) |
| `sql-t17a` | samostalni SQL testovi T17a, [`backend/src/test/sql/file/run-t17a.sh`](../backend/src/test/sql/file/run-t17a.sh), u kontejneru `dsrm-t17a` sa PostgreSQL-om 18 | `bash backend/src/test/sql/file/run-t17a.sh`; kontejner i preduslovi su opisani na početku skripta |
| `sql-t18a` | samostalni SQL testovi T18a, [`backend/src/test/sql/file/run-t18a.sh`](../backend/src/test/sql/file/run-t18a.sh), u kontejneru `dsrm-t18a` sa PostgreSQL-om 18; baseline pad bez migracije, pa tri scenario posle nje (glavni tok, ogled deset upisa, istek) | `bash backend/src/test/sql/file/run-t18a.sh`; kontejner i preduslovi su opisani na početku skripta |
| `sql-t12a` | samostalni SQL testovi T12a, [`backend/src/test/sql/t12a/t12a.sh`](../backend/src/test/sql/t12a/t12a.sh), nad praznim PostgreSQL-om 18 na portu `55439`; primenjuje samo `V1` i `V5` (migracije svog tiketa) | vidi [backend uputstvo](../backend/README.md) |
| `gitleaks` | gitleaks 8.30.1 nad celom git istorijom rezultata spajanja, uključujući ono što je upisano pri razrešavanju konflikta (`--remerge-diff`): pada ako nađe ključ, lozinku ili token. Pada i ako PR doda `.gitleaks.toml` ili `.gitleaksignore`, jer bi oni iz samog PR-a mogli da utišaju nalaz | vidi [ispod](#gitleaks-lokalno) |
| `zavrsna-provera` | testove pomoćnih skripti, uz proveru da workflow, `needs`, `OCEKIVANI` i ova tabela navode iste poslove, pa proveru da su svi poslovi iznad izvršeni i uspešni | `npm ci --prefix .github/scripts`, pa `node --test .github/scripts/provere.test.mjs` |

`zavrsna-provera` pada ako bilo koji očekivani posao padne, bude preskočen (`skipped`), otkazan ili izostane. Lokalne komande pokreći iz korena repozitorijuma. Backend, `sql-t17a` i `sql-t18a` traže upaljen Docker; `sql-t06a` i `sql-t12a` rade i sa lokalnim PostgreSQL-om ([backend uputstvo](../backend/README.md)).

## Kako se čita rezultat

Prema [završnoj proveri](../CONTRIBUTING.md#završna-provera-pre-spajanja), korak 3:

1. Na kartici **Checks** otvori svaki posao iz tabele iznad.
2. U poslovima `backend` i `frontend`, korak „Testovi su zaista izvršeni” ispisuje skupove testova, broj testova u svakom i koliko je skupova očekivano. Proveri da je tvoj novi test na spisku.
3. U poslu `zavrsna-provera`, korak „Šta je provereno” ispisuje SHA rezultata spajanja i njegova dva roditelja: vrh ciljne grane i vrh grane PR-a. Za PR izdanja tu se vidi da novo izvršavanje koristi novi osnovni SHA ([način rada](nacin-rada.md)).
4. U PR priloži link do uspešnog izvršavanja.

Ako posla nema ili piše `skipped`, `zavrsna-provera` je crvena. Ako se workflow uopšte nije pokrenuo (npr. PR ima konflikt sa ciljnom granom ili mu je promenjena ciljna grana), nema ni `zavrsna-provera`, i to je takođe pad. Uzrok otkloni sa nosiocem CI-ja, prema CONTRIBUTING-u.

## Kad dodaješ test ili posao

- **Novi backend ili frontend test** pokreće postojeća komanda, a provera izveštaja ga traži čim ga Gradle, odnosno Vitest pronađe. Spisak se ne održava ručno. Ako alat ne pronađe nijedan test, provera pada. Ako test izuzmeš u podešavanjima (`build.gradle.kts`, `vite.config.ts`), izostaje i sa spiska, pa takva izmena mora biti vidljiva u PR-u.
- **Novi samostalni test** (komanda izvan `./gradlew test` i `npm test`): dodaj posao u workflow. Upiši ga u `needs` i u `OCEKIVANI` posla `zavrsna-provera` i u tabelu iznad. `OCEKIVANI` stoji u env koraka koji pokreće `zavrsna-provera.mjs` ili u env posla: provera traži da spisak bude uz poziv, iako bi skripta dobila i env celog workflow-a. Taj korak se prepoznaje samo po propisanom pozivu: poslednji red njegovog `run:` je tačno `node .github/scripts/zavrsna-provera.mjs`, a korak nema `shell:`, `if:` ni `continue-on-error`. Pominjanje putanje na drugom mestu (komentar, `echo`) nije poziv. Test sastava u `provere.test.mjs` (pokreće ga i `zavrsna-provera`) pada ako posao postoji u workflow-u, a nije upisan na sva tri mesta, ili ako je upisan, a posla nema. Uz to `zavrsna-provera` u CI-ju čita stvarne poslove izvršavanja (GitHub API, dozvola `actions: read`) i pada na svaki posao koji nije u `needs`. API daje prikazano ime posla, pa `name:` posla mora biti isto kao njegov ključ; test sastava pada ako nije (prazno `name:` znači isto što i posao bez njega). Test sastava pada i ako `zavrsna-provera` nema `if: always()`, ako drugi posao ima `if:` ili `continue-on-error` (preskočen posao GitHub računa kao uspeh), ili ako korak ima `continue-on-error` ili `if:` različit od `failure()`. Workflow se čita YAML parserom (paket `yaml`), pa zapis posla nije bitan: blok, jedan red, YAML sidro i alias (alias preuzima i `name:` posla sa sidrom). Ključevi i vrednosti se čitaju kao tekst, kako su napisani (posao `True` ostaje `True`). Sufiks sa vrednostima matrice (npr. `backend (21)`) prihvata se samo za posao koji u workflow-u ima `strategy.matrix`, i preko sidra (ne `matrix` kao ulaz koraka ni tekst u izrazu), a dva posla sa istim imenom ruše proveru.
- **Samostalni test za koji niko nije dodao posao** ne vidi nijedna provera. Posao zato dodaje autor testa, a proverava se u pregledu PR-a ([granice](#granice)).
- **Novi skup arhitektonskih provera** traži se već kao pronađena klasa. Ime klase dodaj i na spisak u koraku „Testovi su zaista izvršeni” posla `backend`, da provera padne i ako klasa nestane ili bude izuzeta.

## gitleaks lokalno

gitleaks se pokreće iz zvanične Docker slike, pa se ništa ne instalira. Iz korena repozitorijuma:

```sh
docker run --rm -v "$(pwd):/repo" ghcr.io/gitleaks/gitleaks:v8.30.1 git --redact -v --log-opts="--remerge-diff --full-history HEAD" /repo
```

Putanja repoa u `-v` zavisi od toga gde radi Docker Engine:

- **Docker Desktop na Windowsu:** u PowerShell-u umesto `"$(pwd):/repo"` piši `"${PWD}:/repo"`. U Git Bash-u dodaj `MSYS_NO_PATHCONV=1` na početak komande, jer Git Bash inače menja putanju `/repo`.
- **Docker Engine u WSL-u, a komanda se kuca u Windowsu** (npr. `docker.cmd` koji je prosleđuje u WSL): Docker ne vidi Windows putanju. Piši WSL putanju repoa, npr. `-v "/mnt/c/Users/<korisnik>/…/platforma:/repo"`, a u Git Bash-u i `MSYS_NO_PATHCONV=1`. PowerShell sa `${PWD}` tada javlja `invalid mode: /repo`. Git Bash sa `$(pwd)` tiho montira prazan folder: `scanned ~0 bytes`, `no leaks found` i izlaz `0`, iako ništa nije provereno.

Skenira se samo ono što je u commit-ovima. Tajni nema kad je izlaz `0`, poruka je `no leaks found`, a red `scanned ~… bytes` pokazuje više od nule.

Tajna koja je jednom ušla u istoriju ostaje u repozitorijumu i posle brisanja fajla, pa je treba zameniti (opozvati) na servisu kome pripada.

## Uslov spajanja

Za spajanje u `dev` GitHub zahteva PR, ažurnu granu i uspešan posao `zavrsna-provera` iz GitHub Actions. Pravilo važi i za administratore. Nosilac tiketa može sam da spoji PR posle nezavisnog LLM pregleda. Ako GitHub označi granu kao zastarelu, uskladi je sa `origin/dev`, pošalji novu verziju i sačekaj novo izvršavanje. [Koraci za studente](../CONTRIBUTING.md#završna-provera-pre-spajanja) · [T03 (#17)](https://github.com/DSRM-Sekcija-RAF/platforma/issues/17).

Za izdanje na `main` mentor bira fiksni SHA kandidata sa `dev` i proverava rezultat njegovog spajanja sa aktuelnim `main`. [Postupak izdanja](nacin-rada.md#kako-mentor-proverava-izdanje-za-main).

## Granice

CI hvata povrede u kodu i slučajne greške. Namerno slabljenje provera vidi samo pregled PR-a: workflow, skripte koje ga proveravaju i testovi su deo samog PR-a, pa ih PR može izmeniti zajedno. Zato izmene u `.github/`, testovima, `backend/build.gradle.kts`, `frontend/vite.config.ts` i `backend/arch/allowlist.txt` pregledaj posebno pažljivo. Provere, na primer, ne vide:

- novi samostalni test za koji još nije dodat posao (postupak dodavanja je iznad);
- uklonjenu anotaciju `@Test` (metoda više nije test, a skup ostaje; `@Test` metodu koja vraća vrednost, npr. Kotlin izrazno telo `fun test() = …`, JUnit odbija i backend posao pada);
- red sa komentarom `gitleaks:allow`, koji gitleaks preskače;
- zaobilaženje propisanog poziva završne skripte u samom Bash-u (npr. `exit 0` pre njega);
- kasniju migraciju koja pokvari garancije T06a ili T17a: SQL poslovi primenjuju samo migracije svog tiketa (T06a: `V2`, `V3`; T17a: `V4`), a `t06a.sh` pokreće samo SQL fajlove sa svog spiska.

Granice arhitektonskih provera su u [backend uputstvu](../backend/README.md#arhitektonske-provere).

## GitHub Actions

CI koristi standardne GitHub-hosted Linux runnere, koji su besplatni za javne repozitorijume. Novi push na isti PR otkazuje prethodno izvršavanje. Provere se pokreću i za izmene dokumentacije. [GitHub Actions — obračun korišćenja](https://docs.github.com/en/actions/concepts/billing-and-usage)
