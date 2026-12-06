#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Usage: CONFIRM_RESTORE=YES $0 /path/to/atlas-postgres-YYYYMMDDTHHMMSSZ.dump" >&2
  exit 2
fi

if [[ "${CONFIRM_RESTORE:-}" != "YES" ]]; then
  echo "Restore replaces objects in the configured PostgreSQL database." >&2
  echo "Create a fresh backup first, then rerun with CONFIRM_RESTORE=YES." >&2
  exit 2
fi

BACKUP_PATH="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
CHECKSUM_PATH="${BACKUP_PATH}.sha256"

if [[ ! -s "$BACKUP_PATH" || ! -s "$CHECKSUM_PATH" ]]; then
  echo "Backup file or checksum file is missing." >&2
  exit 1
fi

BACKUP_DIR="$(dirname "$BACKUP_PATH")"
BACKUP_NAME="$(basename "$BACKUP_PATH")"

(
  cd "$BACKUP_DIR"
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum --check "$(basename "$CHECKSUM_PATH")"
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 --check "$(basename "$CHECKSUM_PATH")"
  else
    echo "Install sha256sum or shasum to verify the backup." >&2
    exit 1
  fi
)

# Validate the archive before changing the target database.
docker compose exec -T db sh -lc 'pg_restore --list >/dev/null' < "$BACKUP_PATH"

echo "Restoring $BACKUP_NAME into the configured PostgreSQL database."
echo "This can replace existing database objects and data."
docker compose exec -T db sh -lc \
  'pg_restore --clean --if-exists --single-transaction --no-owner --no-acl --exit-on-error -U "$POSTGRES_USER" -d "$POSTGRES_DB"' \
  < "$BACKUP_PATH"

echo "PostgreSQL restore completed."
