# Backend

Platforma je modularni monolit u Kotlinu sa PostgreSQL-om. Polazni stek i ugovori su u [arhitekturi MVP-a](../docs/MVP_arhitektura.md). Šest studenata bira samostalne kartice iz [nedeljnog rasporeda](../docs/roadmap-mvp.md). Kolega koji radi na S3 nastavlja od T05a, ostali od kartica za osnovu i odgovarajuće module.

**T06a SQL regresioni testovi** — pokreni iz korena repozitorijuma u Bash-u, uz lokalni PostgreSQL 15+ (provereno na 18.0) i `psql` (komandni klijent za PostgreSQL). Primer koristi port `55439` i pravi privremenu bazu.

```bash
(
  set -e
  db="t06a_test_${BASHPID}_${RANDOM}"
  pg() { command psql -X -h 127.0.0.1 -p 55439 -U postgres -v ON_ERROR_STOP=1 "$@"; }
  tests=(
    backend/src/test/sql/t06a/t06a_email_case_insensitive.sql
    backend/src/test/sql/t06a/t06a_multiple_sessions.sql
    backend/src/test/sql/t06a/t06a_unique_refresh_token_hash.sql
    backend/src/test/sql/t06a/t06a_profile_id_without_cross_schema_fk.sql
  )

  pg -d postgres -Atc 'SHOW server_version;'
  pg -d postgres -c "CREATE DATABASE $db;"
  trap 'pg -d postgres -c "DROP DATABASE $db;"' EXIT
  pg -d "$db" -c 'CREATE SCHEMA auth;' -c 'CREATE SCHEMA users;'

  printf '\nPre migracija:\n'
  for test in "${tests[@]}"; do
    code=0
    output=$(pg -d "$db" -f "$test" 2>&1) || code=$?
    printf '%s\nexit=%s\n' "$output" "$code"
    [[ $code == 3 && $output == *'apply the T06a migration first'* ]]
  done

  printf '\nPrimena migracija:\n'
  pg -d "$db" \
    -f backend/src/main/resources/db/migration/auth/V2__auth_account_and_session.sql \
    -f backend/src/main/resources/db/migration/users/V3__users_profile.sql

  printf '\nPosle migracija:\n'
  for test in "${tests[@]}"; do
    pg -d "$db" -f "$test"
    printf 'exit=0\n'
  done
)
```

Pre migracija sva četiri testa očekivano padaju jer šeme nemaju tabele; posle migracija sva četiri prolaze. Pogledaj [prvobitni zapis neuspeha](src/test/sql/t06a/t06a-baseline-failures.txt) i [izlaz ponovljene provere pre i posle migracija](src/test/sql/t06a/t06a-verification.txt).


Dok test ima samostalnu komandu, u ovaj README pri njegovom spajanju dodaj tu komandu (ili link do uputstva uz test). Kada ga preuzme zajednička komanda, ažuriraj unos.

Okruženje za prvi tiket i nastavak posle spajanja opisani su u [smernicama za lokalni rad](../docs/lokalni-pocetak.md).

## Potrebni alati

- **JDK 17 ili noviji** za pokretanje Gradle-a (zahtev Gradle-a 9; isprobano sa 21). Projekat se prevodi za **Javu 25**; ako JDK 25 nije instaliran, Gradle ga preuzima sam (toolchain).
- **Docker** sa Compose v2, upaljen dok radiš: testovi i lokalna baza rade u kontejnerima.
- Gradle se ne instalira: koristi se wrapper (`./gradlew`, na Windowsu u PowerShell-u `.\gradlew.bat`).

## Prvi put

Sve komande se kucaju iz foldera `backend/`.

```sh
cp .env.example .env
```

`.env` drži lozinku lokalne baze i ne ulazi u repo.

## Testovi

```sh
./gradlew test
```

Testovi sami podižu praznu bazu `postgres:18` kroz Testcontainers i posle je brišu. Ne treba ručno pokretati bazu, ali Docker mora da radi.

Pojedinačan test: `./gradlew test --tests 'rs.raf.dsrm.PokretanjeNaPraznojBaziTest'`.

Gradle preskače testove (`Task :test UP-TO-DATE`) ako se ništa nije promenilo od poslednjeg prolaza. Za [završnu proveru pred spajanje](../CONTRIBUTING.md#završna-provera-pre-spajanja) ih zato pokreni ponovo: `./gradlew test --rerun`.

## Pokretanje aplikacije

```sh
./gradlew bootRun
```

Spring Boot sam pokreće bazu iz `compose.yaml` (PostgreSQL 18), povezuje se na nju i pri startu primenjuje migracije. Provera zdravlja:

```sh
curl http://localhost:8080/actuator/health
```

U Windows PowerShell-u kucaj `curl.exe`: tamo je `curl` drugi alat (`Invoke-WebRequest`), koji odgovor `503` prijavljuje kao grešku umesto da ga samo ispiše.

Kad baza radi, odgovor je `200` sa `"status":"UP"` i `"db":{"status":"UP"}`. Kad baza ne radi, odgovor je `503` sa `"status":"DOWN"` i `"db":{"status":"DOWN"}`. Taj odgovor stiže tek posle oko 30 s, koliko aplikacija čeka na vezu sa bazom (podrazumevani `connection-timeout` za Hikari).

Bazu možeš voditi i ručno: `docker compose up -d`, `docker compose stop`, `docker compose down`. Podaci ostaju u volumenu `pgdata`; briše ih tek `docker compose down -v`. Baza je dostupna samo sa tvog računara (`127.0.0.1`).

## Migracije

Flyway primenjuje migracije automatski pri svakom startu aplikacije i u testovima; posebna komanda ne postoji.

- Mesto: `src/main/resources/db/migration/<šema>/V<broj>__<opis>.sql` (§4.4). Između broja i opisa idu dve donje crte; pogrešno ime ruši start (`Invalid versioned migration name format`), umesto da se migracija tiho preskoči.
- `V1` pravi prazne šeme `auth`, `users`, `guild`, `message`, `file` i `platform` (T01). Tvoja migracija ne pravi šemu.
- Broj verzije je zajednički za ceo backend: dva fajla ne smeju imati isti broj, ni u različitim folderima (aplikacija tada ne startuje: `Found more than one migration with version …`). Ako tiket ima migracije za dve šeme, drugi fajl dobija podverziju, npr. `auth/V2__…sql` i `users/V2_1__…sql` (verzija 2.1).
- Prve SQL kartice imaju različite verzije: `V2` i `V3` T06a (spojeno, [#68](https://github.com/DSRM-Sekcija-RAF/platforma/pull/68)), `V4` T17a ([#43](https://github.com/DSRM-Sekcija-RAF/platforma/issues/43#issuecomment-7489705274)), `V5` T12a ([#32](https://github.com/DSRM-Sekcija-RAF/platforma/issues/32#issuecomment-7491572894)). Spajaju se rastućim redom ([raspored](../docs/roadmap-mvp.md), „Dogovor na početku prve sesije”). Ako ranija migracija kasni, kasnija može da se spoji prva; zakašnjela tada pre svog prvog spajanja dobija sledeću slobodnu verziju. Verzija niža od već primenjene ruši start nad postojećom bazom (`Detected resolved migration not applied to database`), a testovi to ne vide jer uvek kreću od prazne baze.
- Primenjena migracija se ne menja. Ispravka ide kao nova migracija.

### Provera pred spajanje migracije

Pri spajanju se proveravaju prazna baza i nadogradnja sa prethodnog stanja na `dev` ([raspored](../docs/roadmap-mvp.md), „Dogovor na početku prve sesije”; [lokalni početak](../docs/lokalni-pocetak.md) §2).

1. **Prazna baza:** `./gradlew test --rerun`. Test `PokretanjeNaPraznojBaziTest` primenjuje sve migracije na praznu bazu.
2. **Nadogradnja:** lokalna baza se prvo dovede na stanje sa `dev`, pa se pokrene tvoja grana (posle `git merge origin/dev`).

   ```sh
   git fetch origin
   git switch --detach origin/dev
   docker compose down -v      # briše lokalnu bazu, da krene od stanja na dev
   ./gradlew bootRun           # kad se u logu pojavi "Started", zaustavi sa Ctrl+C
   git switch <tvoja-grana>
   ./gradlew bootRun
   ```

   U logu drugog starta treba da piše `Migrating schema "public" to version "<tvoja verzija> - …"` i `Successfully applied`, a `curl http://localhost:8080/actuator/health` vraća `200`. Ako koristiš zamenski put iz „Ako nešto ne radi”, oba starta pokreni tom komandom.

## Ako nešto ne radi

- **Port 5432 je zauzet** (npr. lokalno instaliran PostgreSQL ili drugi kontejner): u `.env` postavi `POSTGRES_PORT=5433`. Ako port drži drugi kontejner, `docker compose up -d` javlja `port is already allocated`. Ako ga drži PostgreSQL instaliran na Windowsu, a Docker radi u WSL-u, pokretanje baze ne javlja grešku: aplikacija stigne do tog PostgreSQL-a i javi `password authentication failed for user "platforma"` ili da korisnik `platforma` ne postoji.
- **Port 8080 je zauzet:** `./gradlew bootRun --args='--server.port=8081'`.
- **Spring ne može da pokrene `docker`** (`Cannot run program "docker"`, npr. kad Docker radi samo u WSL-u, bez Docker Desktop-a): podigni bazu ručno i isključi automatsko pokretanje. Port i lozinka su iz `.env`.

  ```sh
  docker compose up -d
  SPRING_DATASOURCE_PASSWORD='<POSTGRES_PASSWORD iz .env>' ./gradlew bootRun --args='--spring.docker.compose.enabled=false --spring.datasource.url=jdbc:postgresql://localhost:<POSTGRES_PORT iz .env>/platforma --spring.datasource.username=platforma'
  ```

  U Windows PowerShell-u:

  ```powershell
  docker compose up -d
  $env:SPRING_DATASOURCE_PASSWORD='<POSTGRES_PASSWORD iz .env>'; .\gradlew.bat bootRun --args='--spring.docker.compose.enabled=false --spring.datasource.url=jdbc:postgresql://localhost:<POSTGRES_PORT iz .env>/platforma --spring.datasource.username=platforma'
  ```

  Lozinka ide kroz promenljivu, da ne bi morala da se piše pod navodnicima unutar `--args`.
- **Testcontainers ne nalazi Docker:** Docker mora biti dostupan Javi. Docker Desktop radi bez podešavanja; za druge postavke vidi [podržana Docker okruženja](https://java.testcontainers.org/supported_docker_environment/).

## Isprobane verzije (T01)

| Alat | Verzija |
|---|---|
| Spring Boot | 4.1.3 |
| Spring Modulith | 2.1.1 |
| Kotlin | 2.3.21 |
| Gradle (wrapper) | 9.9.3 |
| JDK | 25.0.3; 25.0.5.1 (Azul Zulu, preuzeo Gradle) |
| PostgreSQL | 18.7 (`postgres:18`) |
| Flyway | 12.4.0 |
| Testcontainers | 2.0.5 |
| Docker Engine | 29.9.3 (u WSL-u, linux/arm64) |
| Docker Compose | v5.7.2 |
| JDK za pokretanje Gradle-a | 21.0.12 |
| Operativni sistem | Windows 11 Pro, ARM64 |

Gde je šta isprobano:
- testovi (`./gradlew test`) i zamenski put iz „Ako nešto ne radi”: Windows 11 ARM64, Docker Engine u WSL-u;
- `./gradlew bootRun` sa automatskim pokretanjem baze: Windows 11 ARM64 sa Docker CLI-jem za Windows i Linux arm64 (kontejner `eclipse-temurin:25-jdk`), oba u nezavisnom pregledu.
