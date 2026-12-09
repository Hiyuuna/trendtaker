#!/usr/bin/env bash
set -uo pipefail

# 앱 밖에서 앱을 지켜본다. 수집 실패 알림은 앱 안에서 보내서, 앱이 죽거나 수집이 아예 안 돌면 알림도 오지 않는다.
# cron으로 10분마다 돌리고, 문제가 이어지면 한 번만 알리고 풀리면 복구 알림을 보낸다.
APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
STATE_DIR=${STATE_DIR:-/var/lib/trendtaker-watchdog}
DISK_LIMIT=${DISK_LIMIT:-85}
STATUS_URL=${STATUS_URL:-http://localhost:8080/status}

log() { echo "$(date -u +%FT%TZ) $*"; }
source "$APP_DIR/deploy/notify.sh"

exec 9>/tmp/trendtaker-watchdog.lock
flock -n 9 || exit 0
mkdir -p "$STATE_DIR"

# check 이름 문제여부(1/0) 몇번째부터알림 알림문구 복구문구
# 문제가 연속으로 threshold번 보이면 한 번 알리고, 알린 뒤 정상이 되면 복구를 알린다.
check() {
    local name=$1 bad=$2 threshold=$3 message=$4 recovered=$5
    local file="$STATE_DIR/$name" count=0
    [[ -f "$file" ]] && count=$(cat "$file")
    if (( bad )); then
        count=$((count + 1))
        echo "$count" > "$file"
        if (( count == threshold )); then
            log "$name: $message"
            notify_alert "$message"
        fi
    elif [[ -f "$file" ]]; then
        if (( count >= threshold )); then
            log "$name: $recovered"
            notify_alert "$recovered"
        fi
        rm -f "$file"
    fi
}

status=$(curl -fsS -m 10 "$STATUS_URL" 2>/dev/null)
down=0
[[ -z "$status" ]] && down=1
# 배포 중 재시작은 1분 안에 끝나므로, 두 번 연속(약 20분) 응답이 없을 때만 알린다.
check down "$down" 2 "앱 응답 없음: /status가 20분 넘게 응답하지 않음" "앱 응답 복구"

stale=0
if (( ! down )) && grep -q '"stale":true' <<< "$status"; then
    stale=1
fi
check stale "$stale" 1 "데이터 멈춤: 26시간 넘게 성공한 수집이 없음" "데이터 갱신 복구"

usage=$(df -P / | awk 'NR == 2 { sub("%", "", $5); print $5 }')
disk=0
(( usage >= DISK_LIMIT )) && disk=1
check disk "$disk" 1 "디스크 사용량 ${usage}% (기준 ${DISK_LIMIT}%)" "디스크 사용량 ${usage}%로 내려옴"
