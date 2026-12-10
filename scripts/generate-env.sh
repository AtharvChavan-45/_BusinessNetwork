#!/usr/bin/env bash
# Creates .env for docker compose from .env.example with freshly generated random secrets.
# Never overwrites an existing .env. Usage: scripts/generate-env.sh [--demo]
#   --demo  also turns on the fictional demo seed data and the demo-login buttons.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -e .env ]; then
  echo ".env already exists; leaving it unchanged." >&2
  exit 1
fi

hex() { openssl rand -hex "$1"; }
cp .env.example .env
set_var() {  # set_var KEY VALUE  (values are hex/base64, so no sed metacharacters except / and +)
  local key="$1" value="$2"
  awk -v k="$key" -v v="$value" 'BEGIN{FS=OFS="="} $1==k {print k "=" v; next} {print}' .env > .env.tmp && mv .env.tmp .env
}
set_var DB_PASSWORD "$(hex 24)"
set_var REDIS_PASSWORD "$(hex 24)"
set_var MINIO_SECRET_KEY "$(hex 24)"
set_var JWT_SECRET "$(openssl rand -base64 48 | tr -d '\n')"
set_var DATA_ENCRYPTION_KEY "$(openssl rand -base64 32 | tr -d '\n')"
set_var GRAFANA_ADMIN_PASSWORD "$(hex 12)"

# Homebrew PostgreSQL commonly holds 5432 on a Mac: pick 5433 for the container if so.
if lsof -nP -iTCP:5432 -sTCP:LISTEN >/dev/null 2>&1; then
  set_var POSTGRES_PORT 5433
  echo "Port 5432 is busy (local PostgreSQL?) — the container will publish 5433."
fi

if lsof -nP -iTCP:8080 -sTCP:LISTEN >/dev/null 2>&1; then
  echo "WARNING: port 8080 is in use ($(lsof -nP -iTCP:8080 -sTCP:LISTEN | awk 'NR==2{print $1}')). Free it (RUN_MAC.md: 'Port 8080 is taken by Jenkins')"
  echo "         or set BACKEND_PORT=8090 and PUBLIC_API_URL=http://localhost:8090 in .env before 'docker compose up'."
fi

if [ "${1:-}" = "--demo" ]; then
  set_var SEED_DEMO_DATA true
  set_var SHOW_DEMO_LOGINS true
  echo "Demo mode: fictional seed data and demo-login buttons enabled."
fi
chmod 600 .env
echo "Wrote .env with generated secrets (Grafana admin password is GRAFANA_ADMIN_PASSWORD in .env)."
