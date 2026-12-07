#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "\${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT_DIR"

# Isolate the Compose project and its volume from normal development data.
export COMPOSE_PROJECT_NAME="\${COMPOSE_PROJECT_NAME:-atlas-restore-drill-\${GITHUB_RUN_ID:-local}}"
export POSTGRES_PASSWORD="\${POSTGRES_PASSWORD:-restore-drill-only-password}"
BACKUP_DIR="$(mktemp -d)"
export BACKUP_DIR

cleanup() {
  docker compose down --volumes --remove-orphans
  rm -rf "$BACKUP_DIR"
}
trap cleanup EXIT

docker compose up -d db

ready=0
for attempt in $(seq 1 60); do
  if docker compose exec -T db sh -lc \
    'pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 2
done
if [[ "$ready" -ne 1 ]]; then
  echo "Temporary PostgreSQL database did not become ready." >&2
  docker compose logs db >&2 || true
  exit 1
fi

docker compose exec -T db sh -lc \
  'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
CREATE TABLE public.restore_drill (
  id integer PRIMARY KEY,
  marker text NOT NULL
);
INSERT INTO public.restore_drill (id, marker) VALUES (1, 'before-backup');
SQL

./backend/scripts/backup-postgres.sh
BACKUP_FILE="$(find "$BACKUP_DIR" -maxdepth 1 -type f -name '*.dump' -print -quit)"
if [[ -z "$BACKUP_FILE" || ! -s "$BACKUP_FILE" ]]; then
  echo "Backup script did not produce a non-empty dump." >&2
  exit 1
fi

docker compose exec -T db sh -lc \
  'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
UPDATE public.restore_drill SET marker = 'changed-after-backup' WHERE id = 1;
INSERT INTO public.restore_drill (id, marker) VALUES (2, 'must-disappear-after-restore');
SQL

CONFIRM_RESTORE=YES ./backend/scripts/restore-postgres.sh "$BACKUP_FILE"

ACTUAL="$(docker compose exec -T db sh -lc \
  'psql -At -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT string_agg(id::text || chr(58) || marker, chr(44) ORDER BY id) FROM public.restore_drill"')"
EXPECTED="1:before-backup"
if [[ "$ACTUAL" != "$EXPECTED" ]]; then
  echo "Restore verification failed: expected '$EXPECTED', got '$ACTUAL'." >&2
  exit 1
fi

echo "PostgreSQL backup/restore drill passed: restored data matches the pre-backup snapshot."
