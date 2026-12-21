#!/usr/bin/env bash
set -euo pipefail

APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
DEPLOY_ENV="$APP_DIR/.env.deploy"
IMAGE=ghcr.io/hiyuuna/trendtaker:latest
PREVIOUS=trendtaker-app:previous
FAILED_FILE=/var/lib/trendtaker-deploy/failed-image
COMPOSE=(docker compose -f "$APP_DIR/compose.prod.yaml")

log() { echo "$(date -u +%FT%TZ) $*"; }
source "$APP_DIR/deploy/notify.sh"

# /status의 version을 읽는다. 응답이 없으면 빈 값.
status_version() {
    curl -fs http://localhost:8080/status | grep -o '"version":"[^"]*"' | cut -d'"' -f4 || true
}

# 정상 배포와 롤백이 같은 기준으로 응답을 확인한다. 최대 30번, 5초 간격.
wait_ready() {
    for _ in $(seq 1 30); do
        if curl -fs http://localhost:8080/status > /dev/null; then
            return 0
        fi
        sleep 5
    done
    return 1
}

# 배포 전후의 여유 메모리와 스왑 사용량(MB). 배포 때 메모리가 얼마나 몰리는지 로그로 남긴다.
mem_line() {
    awk '/^MemAvailable:/ { a = $2 } /^SwapTotal:/ { t = $2 } /^SwapFree:/ { f = $2 }
         END { printf "available %dMB, swap used %dMB", a / 1024, (t - f) / 1024 }' /proc/meminfo
}

# 수집이 도는 중인지 /status로 본다. 수집과 새 이미지 받기, 재시작이 겹치면 1GiB 서버에서 스왑이 몰린다.
# 수집 기록이 RUNNING으로 남은 채 멈춘 경우 배포가 영영 막히지 않게, 시작한 지 COLLECT_WAIT_MAX초가 넘으면 도는 것으로 보지 않는다.
# 앱이 응답하지 않거나 시각을 읽지 못하면 미루지 않는다(고친 버전을 배포해야 할 수 있다).
collecting() {
    local status started age
    status=$(curl -fs -m 10 http://localhost:8080/status) || return 1
    grep -q '"lastCollect":{"status":"RUNNING"' <<< "$status" || return 1
    started=$(grep -o '"startedAt":"[^"]*"' <<< "$status" | head -n 1 | cut -d'"' -f4)
    age=$(( $(date -u +%s) - $(date -u -d "$started" +%s 2> /dev/null || echo 0) ))
    (( age < COLLECT_WAIT_MAX ))
}

exec 9>/tmp/trendtaker-deploy.lock
flock -n 9 || exit 0

if [[ -f "$DEPLOY_ENV" ]]; then source "$DEPLOY_ENV"; fi
now=$((10#$(date -u +%H%M)))
if [[ -n "${PAUSE_FROM:-}" && -n "${PAUSE_TO:-}" ]] && (( now >= 10#$PAUSE_FROM && now <= 10#$PAUSE_TO )); then
    exit 0
fi

COLLECT_WAIT_MAX=${COLLECT_WAIT_MAX:-3600}
if collecting; then
    log "collection running, deploy deferred to the next run"
    exit 0
fi

mkdir -p "$(dirname "$FAILED_FILE")"
cd "$APP_DIR"

before=$(docker image inspect --format '{{.Id}}' "$IMAGE" 2>/dev/null || echo none)
"${COMPOSE[@]}" pull -q app
after=$(docker image inspect --format '{{.Id}}' "$IMAGE")

if [[ "$before" == "$after" ]]; then
    exit 0
fi

if [[ -f "$FAILED_FILE" && "$(cat "$FAILED_FILE")" == "$after" ]]; then
    if [[ "$before" != none ]]; then
        docker tag "$before" "$IMAGE"
    fi
    exit 0
fi

log "new image $after"
running=$(status_version)
if [[ "$before" != none ]]; then
    docker tag "$before" "$PREVIOUS"
fi
sudo -u "$(stat -c %U "$APP_DIR")" git -C "$APP_DIR" pull --ff-only -q || log "git pull failed, continuing with current compose file"

# 시작 실패와 응답 없음 모두 같은 방법으로 이전 이미지로 되돌린다.
# 되돌린 뒤에도 응답과 버전을 확인해서, 확인된 경우에만 롤백 완료로 기록한다.
rollback() {
    log "$1, rolling back"
    echo "$after" > "$FAILED_FILE"
    if [[ "$before" == none ]]; then
        log "no previous image, cannot roll back"
        notify_alert "배포 롤백 실패: 이전 이미지 없음 ($2)"
        exit 1
    fi
    if ! docker tag "$PREVIOUS" "$IMAGE" || ! "${COMPOSE[@]}" up -d app; then
        log "rollback start failed"
        notify_alert "배포 롤백 실패: 재시작 실패"
        exit 1
    fi
    if ! wait_ready; then
        log "rollback did not respond"
        notify_alert "배포 롤백 실패: 응답 없음"
        exit 1
    fi
    local version
    version=$(status_version)
    if [[ -n "$running" && "$version" == "$running" ]]; then
        log "rolled back to $before, verified"
        notify_alert "배포 롤백 완료(응답 확인): $2"
    else
        log "rolled back, version unverified (before ${running:-unknown}, now ${version:-unknown})"
        notify_alert "배포 롤백 완료(버전 미확인): $2"
    fi
    exit 1
}

log "memory before deploy: $(mem_line)"
if ! "${COMPOSE[@]}" up -d app; then
    rollback "app failed to start" "새 버전 컨테이너가 시작되지 않아 이전 버전으로 되돌림"
fi

if wait_ready; then
    log "deployed $after"
    log "memory after deploy: $(mem_line)"
    version=$(status_version)
    notify "배포 완료 ${version:-$after}"
    rm -f "$FAILED_FILE"
    docker image prune -f > /dev/null
    # 시작 작업이 끝나길 1분 기다린 뒤, 첫 화면 요청을 하나씩 불러 캐시를 채운다.
    sleep 60
    for path in "/trending?limit=30&period=day&sort=gained" "/trending/rising?limit=30" /trending/owners /trending/topics /trending/streaks /ai/summaries; do
        warm=$(curl -s -o /dev/null -m 90 -w "%{http_code} %{time_total}s" "http://localhost:8080$path" || true)
        log "warmed $path: ${warm:-failed}"
    done
    log "memory after warm-up: $(mem_line)"
    exit 0
fi

rollback "app did not respond within 150s" "새 버전이 150초 안에 응답하지 않아 이전 버전으로 되돌림"
