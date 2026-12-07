# Backend

Platforma je modularni monolit u Kotlinu sa PostgreSQL-om. Polazni stek i ugovori su u [arhitekturi MVP-a](../docs/MVP_arhitektura.md). Šest studenata bira samostalne kartice iz [nedeljnog rasporeda](../docs/roadmap-mvp.md). Kolega koji radi na S3 nastavlja od T05a, ostali od kartica za osnovu i odgovarajuće module.

Proverene zajedničke komande za start, migracije i testiranje stižu uz T01. Uz svaku raniju samostalnu proveru navedite komandu kojom se može ponoviti.

**T06a SQL regresioni testovi** — pokreni iz korena repozitorijuma u Bash-u, uz lokalni PostgreSQL 15+ (provereno na 18.0) i `psql` (komandni klijent za PostgreSQL). Primer koristi port `55439` i pravi privremenu bazu.

```bash
(
  set -e
  db="t06a_test_${BASHPID}_${RANDOM}"
  pg() { command psql -X -h 127.0.0.1 -p 55439 -U postgres -v ON_ERROR_STOP=1 "$@"; }
  tests=(
    backend/test/sql/t06a_email_case_insensitive.sql
    backend/test/sql/t06a_multiple_sessions.sql
    backend/test/sql/t06a_unique_refresh_token_hash.sql
    backend/test/sql/t06a_profile_id_without_cross_schema_fk.sql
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

Pre migracija sva četiri testa očekivano padaju jer šeme nemaju tabele; posle migracija sva četiri prolaze. Pogledaj [prvobitni zapis neuspeha](test/sql/t06a-baseline-failures.txt) i [izlaz ponovljene provere pre i posle migracija](test/sql/t06a-verification.txt).


Dok test ima samostalnu komandu, u ovaj README pri njegovom spajanju dodaj tu komandu (ili link do uputstva uz test). Kada ga preuzme zajednička komanda, ažuriraj unos.

Okruženje za prvi tiket i nastavak posle spajanja opisani su u [smernicama za lokalni rad](../docs/lokalni-pocetak.md).
