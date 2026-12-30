#!/usr/bin/env bash
# Restore a backup into a NEW database (default) so you can inspect it first, or over the live one with --replace.
#   scripts/restore-db.sh backups/codetrack-20260101-020000.dump              -> database codetrack_restore
#   scripts/restore-db.sh backups/codetrack-20260101-020000.dump --replace    -> drops and recreates the live database (stop the backend first!)
set -euo pipefail
cd "$(dirname "$0")/.."
set -a; [ -f .env ] && . ./.env; set +a
FILE="${1:?usage: restore-db.sh <file.dump> [--replace]}"; DB="${POSTGRES_DB:-codetrack}"; USER_="${POSTGRES_USER:-codetrack}"
TARGET="${DB}_restore"
if [ "${2:-}" = "--replace" ]; then
  read -r -p "This DROPS database '$DB' and replaces it with $FILE. Type the database name to confirm: " ans
  [ "$ans" = "$DB" ] || { echo aborted; exit 1; }
  TARGET="$DB"
fi
psql_() { docker compose exec -T postgres psql -U "$USER_" -d postgres -v ON_ERROR_STOP=1 "$@"; }
psql_ -c "DROP DATABASE IF EXISTS \"$TARGET\" WITH (FORCE)" -c "CREATE DATABASE \"$TARGET\""
docker compose exec -T postgres pg_restore -U "$USER_" -d "$TARGET" --no-owner --exit-on-error < "$FILE"
echo "restored into database '$TARGET'"
docker compose exec -T postgres psql -U "$USER_" -d "$TARGET" -tAc "select 'users', count(*) from users union all select 'problems', count(*) from problems union all select 'submissions', count(*) from submissions"
