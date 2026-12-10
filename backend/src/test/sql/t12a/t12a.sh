#!/usr/bin/env bash
# T12a SQL regresioni testovi (samostalna provera; issue #32).
# Obrazac: backend/src/test/sql/t06a/t06a.sh (T06a, issue #21).
# Pokretanje iz korena repozitorijuma: bash backend/src/test/sql/t12a/t12a.sh
# Potrebni su PostgreSQL 15+ na 127.0.0.1:55439 (korisnik postgres, bez lozinke) i psql.

(
  set -e
  db="t12a_test_${BASHPID}_${RANDOM}"
  pg() { command psql -X -h 127.0.0.1 -p 55439 -U postgres -v ON_ERROR_STOP=1 "$@"; }
  tests=(
    backend/src/test/sql/t12a/t12a_normalni_tok.sql
    backend/src/test/sql/t12a/t12a_fallback_tok.sql
    backend/src/test/sql/t12a/t12a_rollback_seq.sql
    backend/src/test/sql/t12a/t12a_dupli_client_id.sql
    backend/src/test/sql/t12a/t12a_oblik_seme.sql
    backend/src/test/sql/t12a/t12a_poruka_bez_brojaca.sql
  )

  pg -d postgres -Atc 'SHOW server_version;'
  pg -d postgres -c "CREATE DATABASE $db;"
  trap 'pg -d postgres -c "DROP DATABASE $db;"' EXIT
  pg -d "$db" -c 'CREATE SCHEMA message;'

  printf '\nPre migracija:\n'
  for test in "${tests[@]}"; do
    code=0
    output=$(pg -d "$db" -f "$test" 2>&1) || code=$?
    printf '%s\nexit=%s\n' "$output" "$code"
    [[ $code == 3 && $output == *'apply the T12a migration first'* ]]
  done

  printf '\nPrimena migracija:\n'
  pg -d "$db" \
    -f backend/src/main/resources/db/migration/V1__seme_modula.sql \
    -f backend/src/main/resources/db/migration/message/V5__message_channel_state_i_poruka.sql

  printf '\nPosle migracija:\n'
  for test in "${tests[@]}"; do
    pg -d "$db" -f "$test"
    printf 'exit=0\n'
  done

  # Scenario 3 traži dve istovremene sesije, pa ne može u jedan .sql fajl:
  # A drži bravu reda channel_state, B dokazuje da čeka, pa dobija sledeći seq.
  printf '\nKonkurentna dodela seq (dve sesije):\n'
  export T12A_DIR="$(mktemp -d)"
  pg -d "$db" -f backend/src/test/sql/t12a/t12a_konkurentno_a.sql &
  a_pid=$!
  pg -d "$db" -f backend/src/test/sql/t12a/t12a_konkurentno_b.sql
  wait "$a_pid"
  rm -rf "$T12A_DIR"
)
