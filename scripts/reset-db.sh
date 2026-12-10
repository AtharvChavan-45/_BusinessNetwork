#!/usr/bin/env bash
# Drops and recreates the LOCAL development database "fbn" (Homebrew PostgreSQL).
# Everything in it is deleted. The backend re-applies the Flyway migrations on its next start and,
# with the dev profile, re-seeds the fictional demo data.
#
# Usage: scripts/reset-db.sh [--yes]
# Env:   PGHOST (default localhost), PGPORT (default 5432), DB_NAME (default fbn), DB_OWNER (default fbn)
set -euo pipefail

export PGHOST="${PGHOST:-localhost}" PGPORT="${PGPORT:-5432}"
DB_NAME="${DB_NAME:-fbn}"
DB_OWNER="${DB_OWNER:-fbn}"

case "$PGHOST" in
  localhost|127.0.0.1|::1) ;;
  *) echo "Refusing to reset a non-local database host ($PGHOST)." >&2; exit 1 ;;
esac

if [ "${1:-}" != "--yes" ]; then
  read -r -p "This deletes ALL data in database '$DB_NAME' on $PGHOST:$PGPORT. Type the database name to continue: " answer
  [ "$answer" = "$DB_NAME" ] || { echo "Cancelled."; exit 1; }
fi

if pgrep -f "fbn-backend.*\.jar|spring-boot:run" >/dev/null 2>&1; then
  echo "Stop the backend first (it holds connections to $DB_NAME)." >&2
  exit 1
fi

psql -d postgres -v ON_ERROR_STOP=1 -q <<SQL
DO \$\$ BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = '$DB_OWNER') THEN
    RAISE EXCEPTION 'Role $DB_OWNER does not exist. Create it first (see RUN_MAC.md).';
  END IF;
END \$\$;
SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '$DB_NAME' AND pid <> pg_backend_pid();
DROP DATABASE IF EXISTS $DB_NAME;
CREATE DATABASE $DB_NAME OWNER $DB_OWNER;
SQL
echo "Database '$DB_NAME' recreated. Start the backend to migrate (and seed, with the dev profile)."
