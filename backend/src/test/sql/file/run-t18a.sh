#!/usr/bin/env bash
# T18a · samostalna provera migracije file.upload nad stvarnim PostgreSQL-om
# (issue #45; scenario 1 glavni tok, scenario 2 ogled sa deset upisa,
# scenario 3 istek čuva razlog i MIME tip).
#
# Šta radi:
#   1. u kontejneru pravi novu, praznu bazu t18a_test (stara se briše);
#   2. pravi šemu file (u aplikaciji to radi V1 iz T01);
#   3. baseline: pokreće testove PRE migracije — svi moraju pasti na
#      čuvaru 'apply the T18a migration first';
#   4. primenjuje migraciju V14__upload.sql (verziju dodeljuje mentor na #45);
#   5. pokreće scenarije 1 i 3 (t18a_upload_test.sql);
#   6. ogled scenarioa 2: priprema pending red, pokreće deset paralelnih
#      sesija (t18a_ogled.sql), prebrojava ishode (t18a_ogled_provera.sql).
#
# Preduslov: pokrenut kontejner sa PostgreSQL-om 18, npr.
#   docker run -d --name dsrm-t18a -e POSTGRES_PASSWORD=password postgres:18
#
# Pokretanje iz korena repoa (WSL bash ili git-bash):
#   bash backend/src/test/sql/file/run-t18a.sh
# Drugi kontejner: CONTAINER=ime bash backend/src/test/sql/file/run-t18a.sh
#
# SQL se šalje kroz standardni ulaz (docker exec -i), pa nije potreban lokalni
# psql, a putanje se ne prevode u git-bash-u na Windows-u.

set -euo pipefail

CONTAINER="${CONTAINER:-dsrm-t18a}"
DB=t18a_test
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MIGRATION="$HERE/../../../main/resources/db/migration/file/V14__upload.sql"

psql_in() {
  docker exec -i "$CONTAINER" psql -X -q -v ON_ERROR_STOP=1 -U postgres "$@"
}

docker exec "$CONTAINER" pg_isready -U postgres -q \
  || { echo "Baza u kontejneru $CONTAINER nije spremna." >&2; exit 2; }

echo "== Prazna baza $DB"
psql_in -d postgres -c "DROP DATABASE IF EXISTS $DB WITH (FORCE);" -c "CREATE DATABASE $DB;"
psql_in -d "$DB" -c 'CREATE SCHEMA file;'

echo "== Pre migracija (baseline): svi testovi moraju pasti na čuvaru"
for test in t18a_upload_test.sql t18a_ogled_priprema.sql t18a_ogled_provera.sql; do
  code=0
  output=$(psql_in -d "$DB" < "$HERE/$test" 2>&1) || code=$?
  printf '%s\nexit=%s\n' "$output" "$code"
  [[ $code == 3 && $output == *'apply the T18a migration first'* ]] \
    || { echo "Baseline: $test nije pao na očekivanu poruku čuvara." >&2; exit 1; }
done

echo "== Migracija $(basename "$MIGRATION")"
if [ -f "$MIGRATION" ]; then
  psql_in -d "$DB" < "$MIGRATION"
else
  echo "(migracija još ne postoji — ovo je RED faza; vidi gore izlaz baseline-a)"
  exit 3
fi

echo "== Scenariji 1 i 3: glavni tok i istek"
psql_in -d "$DB" < "$HERE/t18a_upload_test.sql"

echo "== Scenario 2: priprema pending reda"
psql_in -d "$DB" < "$HERE/t18a_ogled_priprema.sql"

echo "== Scenario 2: deset paralelnih sesija pokušava isti uslovni prelaz"
pids=()
for i in $(seq 1 10); do
  psql_in -d "$DB" < "$HERE/t18a_ogled.sql" &
  pids+=($!)
done
for pid in "${pids[@]}"; do
  wait "$pid"
done

echo "== Scenario 2: provera ishoda"
psql_in -d "$DB" < "$HERE/t18a_ogled_provera.sql"

echo "== Sve provere T18a prolaze."
