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

exec 9>/tmp/trendtaker-deploy.lock
flock -n 9 || exit 0

if [[ -f "$DEPLOY_ENV" ]]; then source "$DEPLOY_ENV"; fi
now=$((10#$(date -u +%H%M)))
if [[ -n "${PAUSE_FROM:-}" && -n "${PAUSE_TO:-}" ]] && (( now >= 10#$PAUSE_FROM && now <= 10#$PAUSE_TO )); then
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

if ! "${COMPOSE[@]}" up -d app; then
    rollback "app failed to start" "새 버전 컨테이너가 시작되지 않아 이전 버전으로 되돌림"
fi

if wait_ready; then
    log "deployed $after"
    version=$(status_version)
    notify "배포 완료 ${version:-$after}"
    rm -f "$FAILED_FILE"
    docker image prune -f > /dev/null
    # 새 앱은 순위 캐시가 비어 있어서 첫 방문자가 계산을 기다린다. 시작 작업(검색 색인, AI 요약)이
    # 끝나기를 1분 기다린 뒤, 방문자 한 명처럼 첫 화면 요청을 한 번만 보내 캐시를 채운다.
    # 앱 안에서 시작하자마자 채우면 다른 시작 작업과 메모리가 겹쳐서 밖에서 한 번 부르는 쪽을 골랐다.
    sleep 60
    warm=$(curl -s -o /dev/null -m 60 -w "%{http_code} %{time_total}s" \
        "http://localhost:8080/trending?limit=30&period=day&sort=gained" || true)
    log "first page warmed: ${warm:-failed}"
    exit 0
fi

rollback "app did not respond within 150s" "새 버전이 150초 안에 응답하지 않아 이전 버전으로 되돌림"
