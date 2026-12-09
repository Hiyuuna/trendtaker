#!/usr/bin/env bash
# 종료 코드: 0 복원과 행 수 검증 성공
#           1 행 수 불일치 또는 실패
#           2 복원 성공, 행 수 검증 생략(.counts 없음, ALLOW_NO_COUNTS=1이면 0)
set -euo pipefail
# 중간 명령이 2 같은 코드로 실패해도 '검증 생략'과 섞이지 않도록 실패는 모두 1로 끝낸다.
trap 'exit 1' ERR

ENV_FILE="${TRENDTAKER_R2_ENV:-$HOME/.config/trendtaker/r2.env}"
source "$(cd "$(dirname "$0")/.." && pwd)/deploy/tables.sh"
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

# 암호화된 백업(.sql.gz.age)과 예전 백업(.sql.gz) 중 가장 최근 것을 고른다.
name=$(rclone -q lsf "$BACKUP_REMOTE" --include 'trendtaker-*.sql.gz' --include 'trendtaker-*.sql.gz.age' | sort | tail -n 1)
[[ -n "$name" ]] || { log "no backup found in $BACKUP_REMOTE"; exit 1; }
stamp="${name%.age}"
stamp="${stamp%.sql.gz}"

file="$work/$stamp.sql.gz"
if [[ "$name" == *.age ]]; then
    # 비밀 키는 이 맥에만 있다(age-keygen으로 만든 파일).
    AGE_KEY="${TRENDTAKER_AGE_KEY:-$HOME/.config/trendtaker/age-key.txt}"
    command -v age > /dev/null || { log "age is not installed"; exit 1; }
    [[ -f "$AGE_KEY" ]] || { log "missing $AGE_KEY"; exit 1; }
    rclone -q copyto "$BACKUP_REMOTE/$name" "$work/$name"
    age -d -i "$AGE_KEY" -o "$file" "$work/$name"
    rm -f "$work/$name"
else
    rclone -q copyto "$BACKUP_REMOTE/$name" "$file"
fi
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
for table in "${ALL_TABLES[@]}"; do
    query+="SELECT '$table', COUNT(1) FROM $table; "
done
docker exec -e MYSQL_PWD="$password" "$CONTAINER" mysql -uroot -N -e "$query" trendtaker > "$work/restored.txt"

if [[ ! -f "$expected" ]]; then
    while read -r table rows; do
        log "$table $rows rows"
    done < "$work/restored.txt"
    log "restore ok, row counts NOT checked"
    if [[ "${ALLOW_NO_COUNTS:-}" == 1 ]]; then
        exit 0
    fi
    exit 2
fi

match=true
for table in "${ALL_TABLES[@]}"; do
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
    log "restore ok, row counts match"
    exit 0
else
    log "row counts differ"
    exit 1
fi
