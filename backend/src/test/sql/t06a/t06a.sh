#!/usr/bin/env bash
# T06a SQL regresioni testovi (samostalna provera; issue #21, PR #68; putanje iz PR #71).
# Blok je prenet bez izmene iz backend/README.md (T03, issue #17), da ga README i CI pokreću istom komandom.
# Pokretanje iz korena repozitorijuma: bash backend/src/test/sql/t06a/t06a.sh
# Potrebni su PostgreSQL 15+ na 127.0.0.1:55439 (korisnik postgres, bez lozinke) i psql.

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
