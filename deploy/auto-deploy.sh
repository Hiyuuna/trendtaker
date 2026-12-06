#!/usr/bin/env bash
set -euo pipefail

APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
IMAGE=ghcr.io/hiyuuna/trendtaker:latest
PREVIOUS=trendtaker-app:previous
FAILED_FILE=/var/lib/trendtaker-deploy/failed-image
COMPOSE=(docker compose -f "$APP_DIR/compose.prod.yaml")

log() { echo "$(date -u +%FT%TZ) $*"; }

exec 9>/tmp/trendtaker-deploy.lock
flock -n 9 || exit 0

now=$((10#$(date -u +%H%M)))
if (( now < 30 )); then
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
if [[ "$before" != none ]]; then
    docker tag "$before" "$PREVIOUS"
fi
sudo -u "$(stat -c %U "$APP_DIR")" git -C "$APP_DIR" pull --ff-only -q || log "git pull failed, continuing with current compose file"

"${COMPOSE[@]}" up -d app

for _ in $(seq 1 30); do
    if curl -fs http://localhost:8080/status > /dev/null; then
        log "deployed $after"
        rm -f "$FAILED_FILE"
        docker image prune -f > /dev/null
        exit 0
    fi
    sleep 5
done

log "app did not respond within 150s, rolling back"
echo "$after" > "$FAILED_FILE"
if [[ "$before" != none ]]; then
    docker tag "$PREVIOUS" "$IMAGE"
    "${COMPOSE[@]}" up -d app
    log "rolled back to $before"
fi
exit 1
