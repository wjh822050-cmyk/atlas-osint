#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT_DIR"

BACKUP_DIR="${BACKUP_DIR:-$ROOT_DIR/backups}"
mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"

TIMESTAMP="$(date -u +%Y%m%dT%H%M%SZ)"
BASENAME="atlas-postgres-${TIMESTAMP}.dump"
FINAL_PATH="$BACKUP_DIR/$BASENAME"
TEMP_PATH="${FINAL_PATH}.tmp"

cleanup() {
  rm -f "$TEMP_PATH"
}
trap cleanup EXIT

if ! docker compose exec -T db sh -lc \
  'pg_dump --format=custom --no-owner --no-acl -U "$POSTGRES_USER" -d "$POSTGRES_DB"' \
  > "$TEMP_PATH"; then
  echo "PostgreSQL backup failed; no final backup was written." >&2
  exit 1
fi

if [[ ! -s "$TEMP_PATH" ]]; then
  echo "PostgreSQL returned an empty backup; refusing to publish it." >&2
  exit 1
fi

mv "$TEMP_PATH" "$FINAL_PATH"
chmod 600 "$FINAL_PATH"

(
  cd "$BACKUP_DIR"
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$BASENAME" > "${BASENAME}.sha256"
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$BASENAME" > "${BASENAME}.sha256"
  else
    echo "Install sha256sum or shasum to write a backup checksum." >&2
    rm -f "$FINAL_PATH"
    exit 1
  fi
  chmod 600 "${BASENAME}.sha256"
)

echo "Backup created: $FINAL_PATH"
echo "Checksum: ${FINAL_PATH}.sha256"
