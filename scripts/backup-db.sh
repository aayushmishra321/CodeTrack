#!/usr/bin/env bash
# Logical backup of the CodeTrack database (custom format, compressed). Usage: scripts/backup-db.sh [keep=14]
# Run from the repo root; reads POSTGRES_* from .env. Schedule it with cron (see docs/06-backup-restore.md).
set -euo pipefail
cd "$(dirname "$0")/.."
set -a; [ -f .env ] && . ./.env; set +a
KEEP="${1:-14}"; DB="${POSTGRES_DB:-codetrack}"; USER_="${POSTGRES_USER:-codetrack}"
mkdir -p backups
OUT="backups/${DB}-$(date +%Y%m%d-%H%M%S).dump"
docker compose exec -T postgres pg_dump -U "$USER_" -d "$DB" -Fc --no-owner > "$OUT.partial"
[ -s "$OUT.partial" ] || { echo "backup is empty, keeping nothing" >&2; rm -f "$OUT.partial"; exit 1; }
mv "$OUT.partial" "$OUT"
echo "wrote $OUT ($(du -h "$OUT" | cut -f1))"
ls -1t backups/${DB}-*.dump | tail -n +$((KEEP + 1)) | xargs -r rm -f      # keep the newest $KEEP
