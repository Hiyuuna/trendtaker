#!/usr/bin/env bash
set -euo pipefail

APP_DIR=/home/azureuser/trendtaker
BACKUP_DIR=/var/backups/trendtaker
KEEP_DAYS=7
TABLES=(repositories repo_snapshots collect_runs collect_failures)
COMPOSE=(docker compose -f "$APP_DIR/compose.prod.yaml")

log() { echo "$(date -u +%FT%TZ) $*"; }

exec 9>/tmp/trendtaker-backup.lock
flock -n 9 || exit 0

umask 077
mkdir -p "$BACKUP_DIR"
cd "$APP_DIR"

name="trendtaker-$(date -u +%Y%m%d-%H%M).sql.gz"
tmp="$BACKUP_DIR/.$name.tmp"
trap 'rm -f "$tmp"' EXIT

"${COMPOSE[@]}" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --no-tablespaces --routines --set-gtid-purged=OFF "$MYSQL_DATABASE"' | gzip > "$tmp"

gzip -t "$tmp"

if [[ "$(gzip -dc "$tmp" | tail -n 1)" != *"Dump completed"* ]]; then
    log "dump incomplete"
    exit 1
fi

created=$(gzip -dc "$tmp" | grep -o '^CREATE TABLE `[a-z_]*`' || true)
for table in "${TABLES[@]}"; do
    if [[ "$created" != *"\`$table\`"* ]]; then
        log "missing table $table"
        exit 1
    fi
done

mv "$tmp" "$BACKUP_DIR/$name"
find "$BACKUP_DIR" -name 'trendtaker-*.sql.gz' -mtime +"$KEEP_DAYS" -delete
log "backup $name $(du -h "$BACKUP_DIR/$name" | cut -f1)"
