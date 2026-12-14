#!/usr/bin/env bash
# T19a · samostalna provera migracija blob, resource, resource_version i
# folder_item nad stvarnim PostgreSQL-om.
#
# Šta radi:
#   1. u kontejneru pravi novu, praznu bazu t19a_test (stara se briše);
#   2. pravi šemu file (u aplikaciji to radi V1 iz T01);
#   3. primenjuje migraciju V4__folder.sql (prethodnik T17a);
#   4. primenjuje migracije V5__blob_resource.sql i V6__folder_item.sql;
#   5. pokreće t19a_resource_test.sql; izlazni kod 0 znači da je svih 11
#      scenarija prošlo.
#
# Preduslov: pokrenut kontejner sa PostgreSQL-om 18, npr.
#   docker run --name dsrm-t19a -e POSTGRES_PASSWORD=lokalni-test -p 5433:5432 -d postgres:18
#
# Pokretanje iz korena repoa (git-bash, Linux ili macOS):
#   bash backend/src/test/sql/file/run-t19a.sh
# Drugi kontejner: CONTAINER=ime bash backend/src/test/sql/file/run-t19a.sh
#
# SQL se šalje kroz standardni ulaz (docker exec -i), pa nije potreban lokalni
# psql, a putanje se ne prevode u git-bash-u na Windows-u.

set -euo pipefail

CONTAINER="${CONTAINER:-dsrm-t19a}"
DB=t19a_test
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MIGRATIONS="$HERE/../../../main/resources/db/migration/file"
TEST="$HERE/t19a_resource_test.sql"

psql_in() {
  docker exec -i "$CONTAINER" psql -X -q -v ON_ERROR_STOP=1 -U postgres "$@"
}

docker exec "$CONTAINER" pg_isready -U postgres -q \
  || { echo "Baza u kontejneru $CONTAINER nije spremna." >&2; exit 2; }

echo "== Prazna baza $DB"
psql_in -d postgres -c "DROP DATABASE IF EXISTS $DB WITH (FORCE);" -c "CREATE DATABASE $DB;"
psql_in -d "$DB" -c "CREATE SCHEMA file;"

for m in V4__folder.sql V5__blob_resource.sql V6__folder_item.sql; do
  if [ -f "$MIGRATIONS/$m" ]; then
    echo "== Migracija $m"
    psql_in -d "$DB" < "$MIGRATIONS/$m"
  else
    echo "== Migracija $m (još ne postoji)"
  fi
done

echo "== Test $(basename "$TEST")"
psql_in -d "$DB" < "$TEST"
