#!/usr/bin/env bash
set -euo pipefail

ENV_FILE="${TRENDTAKER_R2_ENV:-$HOME/.config/trendtaker/r2.env}"
TABLES=(repositories repo_snapshots collect_runs collect_failures)
CONTAINER=trendtaker-restore-test
IMAGE=mysql:8.4

log() { echo "$(date -u +%FT%TZ) $*"; }

[[ -f "$ENV_FILE" ]] || { log "missing $ENV_FILE"; exit 1; }
set -a
source "$ENV_FILE"
set +a
[[ -n "${BACKUP_REMOTE:-}" ]] || { log "BACKUP_REMOTE is not set in $ENV_FILE"; exit 1; }
command -v rclone > /dev/null || { log "rclone is not installed"; exit 1; }
docker info > /dev/null 2>&1 || { log "docker is not running"; exit 1; }

work=$(mktemp -d)
cleanup() {
    docker rm -f "$CONTAINER" > /dev/null 2>&1 || true
    rm -rf "$work"
}
trap cleanup EXIT

name=$(rclone -q lsf "$BACKUP_REMOTE" --include 'trendtaker-*.sql.gz' | sort | tail -n 1)
[[ -n "$name" ]] || { log "no backup found in $BACKUP_REMOTE"; exit 1; }
stamp="${name%.sql.gz}"

file="$work/$name"
rclone -q copyto "$BACKUP_REMOTE/$name" "$file"
gzip -t "$file"
log "backup $name $(du -h "$file" | cut -f1)"

expected="$work/expected.txt"
if ! rclone -q copyto "$BACKUP_REMOTE/$stamp.counts" "$expected" 2> /dev/null; then
    rm -f "$expected"
fi

docker rm -f "$CONTAINER" > /dev/null 2>&1 || true
docker pull -q "$IMAGE" > /dev/null
password=$(openssl rand -hex 16)
docker run -d --name "$CONTAINER" \
    -e MYSQL_ROOT_PASSWORD="$password" \
    -e MYSQL_DATABASE=trendtaker \
    "$IMAGE" \
    --character-set-server=utf8mb4 \
    --collation-server=utf8mb4_0900_ai_ci \
    --performance-schema=OFF > /dev/null

ready() { docker logs "$CONTAINER" 2>&1 | grep -q 'ready for connections.*port: 3306'; }
for _ in $(seq 1 60); do
    ready && break
    sleep 2
done
ready || { log "mysql did not start"; exit 1; }

start=$(date +%s)
gzip -dc "$file" | docker exec -i -e MYSQL_PWD="$password" "$CONTAINER" mysql -uroot trendtaker
seconds=$(( $(date +%s) - start ))
log "restored in ${seconds}s"

query=""
for table in "${TABLES[@]}"; do
    query+="SELECT '$table', COUNT(1) FROM $table; "
done
docker exec -e MYSQL_PWD="$password" "$CONTAINER" mysql -uroot -N -e "$query" trendtaker > "$work/restored.txt"

if [[ ! -f "$expected" ]]; then
    while read -r table rows; do
        log "$table $rows rows"
    done < "$work/restored.txt"
    log "restore ok, no counts file to compare"
    exit 0
fi

match=true
for table in "${TABLES[@]}"; do
    restored=$(awk -v t="$table" '$1 == t { print $2 }' "$work/restored.txt")
    backed=$(awk -v t="$table" '$1 == t { print $2 }' "$expected")
    if [[ -n "$restored" && "$restored" == "$backed" ]]; then
        log "$table $restored rows"
    else
        log "$table restored ${restored:-none}, backup ${backed:-none}"
        match=false
    fi
done

if [[ "$match" == true ]]; then
    log "restore ok"
else
    log "row counts differ"
    exit 1
fi
