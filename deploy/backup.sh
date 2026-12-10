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
    # 계정 테이블(비밀번호 해시)이 들어 있어서, 서버 밖으로 보낼 때는 age 공개 키로 암호화한다.
    # 서버에는 공개 키만 두고 풀 수 있는 비밀 키는 맥에만 둔다. 서버가 털려도 R2의 백업은 열 수 없다.
    upload="$name"
    if [[ -n "${BACKUP_AGE_RECIPIENT:-}" ]]; then
        command -v age > /dev/null || { log "age is not installed (sudo apt install age)"; exit 1; }
        age -r "$BACKUP_AGE_RECIPIENT" -o "$BACKUP_DIR/$name.age" "$BACKUP_DIR/$name"
        upload="$name.age"
    else
        log "BACKUP_AGE_RECIPIENT is not set: uploading without encryption"
    fi
    rclone -q copyto "$BACKUP_DIR/$upload" "$BACKUP_REMOTE/$upload"
    rclone -q copyto "$BACKUP_DIR/$counts" "$BACKUP_REMOTE/$counts"
    rm -f "$BACKUP_DIR/$name.age"
    log "uploaded $stamp to $BACKUP_REMOTE"
fi

notify "백업 완료 $name $(du -h "$BACKUP_DIR/$name" | cut -f1)"
