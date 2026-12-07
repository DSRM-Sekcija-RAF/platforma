#!/usr/bin/env bash
# T17a · samostalna provera migracije file.folder nad stvarnim PostgreSQL-om.
#
# Šta radi:
#   1. u kontejneru pravi novu, praznu bazu t17a_test (stara se briše);
#   2. pravi šemu file (u aplikaciji to radi V1 iz T01);
#   3. primenjuje migraciju V4__folder.sql;
#   4. pokreće t17a_folder_test.sql; izlazni kod 0 znači da su svi scenariji prošli.
#
# Preduslov: pokrenut kontejner sa PostgreSQL-om 18, npr.
#   docker run --name dsrm-t17a -e POSTGRES_PASSWORD=lokalni-test -p 5433:5432 -d postgres:18
#
# Pokretanje iz korena repoa (git-bash, Linux ili macOS):
#   bash backend/src/test/sql/file/run-t17a.sh
# Drugi kontejner: CONTAINER=ime bash backend/src/test/sql/file/run-t17a.sh
#
# SQL se šalje kroz standardni ulaz (docker exec -i), pa nije potreban lokalni
# psql, a putanje se ne prevode u git-bash-u na Windows-u.

set -euo pipefail

CONTAINER="${CONTAINER:-dsrm-t17a}"
DB=t17a_test
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MIGRATION="$HERE/../../../main/resources/db/migration/file/V4__folder.sql"
TEST="$HERE/t17a_folder_test.sql"

psql_in() {
  docker exec -i "$CONTAINER" psql -X -q -v ON_ERROR_STOP=1 -U postgres "$@"
}

docker exec "$CONTAINER" pg_isready -U postgres -q \
  || { echo "Baza u kontejneru $CONTAINER nije spremna." >&2; exit 2; }

echo "== Prazna baza $DB"
psql_in -d postgres -c "DROP DATABASE IF EXISTS $DB WITH (FORCE);" -c "CREATE DATABASE $DB;"
psql_in -d "$DB" -c "CREATE SCHEMA file;"

echo "== Migracija $(basename "$MIGRATION")"
if [ -f "$MIGRATION" ]; then
  psql_in -d "$DB" < "$MIGRATION"
else
  echo "(migracija još ne postoji)"
fi

echo "== Test $(basename "$TEST")"
psql_in -d "$DB" < "$TEST"
