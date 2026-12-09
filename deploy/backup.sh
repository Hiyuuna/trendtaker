#!/usr/bin/env bash
set -euo pipefail

APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BACKUP_DIR=/var/backups/trendtaker
KEEP_DAYS=7
REMOTE_ENV="$APP_DIR/.env.backup"
source "$APP_DIR/deploy/tables.sh"
COMPOSE=(docker compose -f "$APP_DIR/compose.prod.yaml")

log() { echo "$(date -u +%FT%TZ) $*"; }
source "$APP_DIR/deploy/notify.sh"

exec 9>/tmp/trendtaker-backup.lock
flock -n 9 || exit 0

umask 077
mkdir -p "$BACKUP_DIR"
cd "$APP_DIR"

stamp="trendtaker-$(date -u +%Y%m%d-%H%M)"
name="$stamp.sql.gz"
counts="$stamp.counts"
tmp="$BACKUP_DIR/.$name.tmp"
# shellcheck disable=SC2154
trap 'status=$?; rm -f "$tmp"; if (( status != 0 )); then notify_alert "백업 실패 (exit $status)"; fi' EXIT

"${COMPOSE[@]}" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --no-tablespaces --routines --set-gtid-purged=OFF "$MYSQL_DATABASE"' | gzip > "$tmp"

gzip -t "$tmp"

if [[ "$(gzip -dc "$tmp" | tail -n 1)" != *"Dump completed"* ]]; then
    log "dump incomplete"
    exit 1
fi

created=$(gzip -dc "$tmp" | grep -o '^CREATE TABLE `[a-z_]*`' || true)
for table in "${ALL_TABLES[@]}"; do
    if [[ "$created" != *"\`$table\`"* ]]; then
        log "missing table $table"
        exit 1
    fi
done

query=""
for table in "${ALL_TABLES[@]}"; do
    query+="SELECT '$table', COUNT(1) FROM $table; "
done
"${COMPOSE[@]}" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot -N -e "$1" "$MYSQL_DATABASE"' sh "$query" > "$BACKUP_DIR/$counts"

mv "$tmp" "$BACKUP_DIR/$name"
find "$BACKUP_DIR" \( -name 'trendtaker-*.sql.gz' -o -name 'trendtaker-*.counts' \) -mtime +"$KEEP_DAYS" -delete
log "backup $name $(du -h "$BACKUP_DIR/$name" | cut -f1)"

if [[ -f "$REMOTE_ENV" ]]; then
    set -a
    source "$REMOTE_ENV"
    set +a
fi

if [[ -n "${BACKUP_REMOTE:-}" ]]; then
    rclone -q copyto "$BACKUP_DIR/$name" "$BACKUP_REMOTE/$name"
    rclone -q copyto "$BACKUP_DIR/$counts" "$BACKUP_REMOTE/$counts"
    log "uploaded $stamp to $BACKUP_REMOTE"
fi

notify "백업 완료 $name $(du -h "$BACKUP_DIR/$name" | cut -f1)"
