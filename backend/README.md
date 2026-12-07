# Backend

Platforma je modularni monolit u Kotlinu sa PostgreSQL-om. Polazni stek i ugovori su u [arhitekturi MVP-a](../docs/MVP_arhitektura.md). Šest studenata bira samostalne kartice iz [nedeljnog rasporeda](../docs/roadmap-mvp.md). Kolega koji radi na S3 nastavlja od T05a, ostali od kartica za osnovu i odgovarajuće module.

Proverene zajedničke komande za start, migracije i testiranje stižu uz T01. Uz svaku raniju samostalnu proveru navedite komandu kojom se može ponoviti.

**T06a SQL regresioni testovi** — ponovljiva provera iz korena repozitorijuma. Primer tačnog lokalnog pokretanja (PostgreSQL 18.0, baza `t06a_test`, lokalni port `55439`):

```sh
psql -X -h 127.0.0.1 -p 55439 -U postgres -d postgres -v ON_ERROR_STOP=1 -c 'DROP DATABASE IF EXISTS t06a_test WITH (FORCE);' -c 'CREATE DATABASE t06a_test;'
psql -X -h 127.0.0.1 -p 55439 -U postgres -d t06a_test -v ON_ERROR_STOP=1 -f backend/src/main/resources/db/migration/auth/V1__auth_account_and_session.sql -f backend/src/main/resources/db/migration/users/V1__users_profile.sql
for test in backend/test/sql/t06a_email_case_insensitive.sql backend/test/sql/t06a_multiple_sessions.sql backend/test/sql/t06a_unique_refresh_token_hash.sql backend/test/sql/t06a_profile_id_without_cross_schema_fk.sql; do psql -X -h 127.0.0.1 -p 55439 -U postgres -d t06a_test -v ON_ERROR_STOP=1 -f "$test" || exit $?; done
```

Na čistoj bazi migracije naprave šeme `auth` i `users`. Pre migracija sva četiri testa pala su očekivano zbog nedostajućih tabela; posle migracija sva četiri su prošla. Zabeleženi su izlazi i greške u [`backend/test/sql/t06a-baseline-failures.txt`](test/sql/t06a-baseline-failures.txt).


Dok test ima samostalnu komandu, u ovaj README pri njegovom spajanju dodaj tu komandu (ili link do uputstva uz test). Kada ga preuzme zajednička komanda, ažuriraj unos.

Okruženje za prvi tiket i nastavak posle spajanja opisani su u [smernicama za lokalni rad](../docs/lokalni-pocetak.md).
