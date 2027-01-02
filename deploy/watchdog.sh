#!/usr/bin/env bash
set -uo pipefail

# 앱 밖에서 앱을 지켜본다. 수집 실패 알림은 앱 안에서 보내서, 앱이 죽거나 수집이 아예 안 돌면 알림도 오지 않는다.
# cron으로 10분마다 돌리고, 문제가 이어지면 한 번만 알리고 풀리면 복구 알림을 보낸다.
APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
STATE_DIR=${STATE_DIR:-/var/lib/trendtaker-watchdog}
DISK_LIMIT=${DISK_LIMIT:-85}
STATUS_URL=${STATUS_URL:-http://localhost:8080/status}
# DB를 거치지 않는 정적 파일. 이것까지 응답이 없으면 DB가 아니라 앱이 멈춘 것이다.
ALIVE_URL=${ALIVE_URL:-http://localhost:8080/favicon.svg}
DEPLOY_LOCK=${DEPLOY_LOCK:-/tmp/trendtaker-deploy.lock}
BACKUP_DIR=${BACKUP_DIR:-/var/backups/trendtaker}
BACKUP_MAX_HOURS=${BACKUP_MAX_HOURS:-26}
# 메모리 기준. 여유 메모리(MB), 스왑 사용률(%), 스왑에서 읽어 오는 속도(초당 쪽 수, 한 쪽은 4KB).
MEM_LIMIT=${MEM_LIMIT:-50}
SWAP_LIMIT=${SWAP_LIMIT:-80}
SWAPIN_LIMIT=${SWAPIN_LIMIT:-100}
MEMINFO=${MEMINFO:-/proc/meminfo}
VMSTAT=${VMSTAT:-/proc/vmstat}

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

# 컨테이너는 떠 있는데 앱이 멈추면 Docker의 재시작 정책이 살리지 못한다. 20분째 정적 파일도 못 주면 한 번만 다시 켠다.
# DB만 멈췄을 때는 다시 켜지 않는다. 앱은 메모리에 둔 순위로 화면을 계속 보여 주는데, 다시 켜면 그것까지 사라진다.
restart_app() {
    # 배포 중이면 배포 스크립트가 응답 확인과 되돌리기를 하므로 끼어들지 않는다.
    exec 8> "$DEPLOY_LOCK"
    flock -n 8 || { log "deploy running, restart skipped"; return 1; }
    log "app is not answering, restarting"
    if timeout 120 docker compose -f "$APP_DIR/compose.prod.yaml" restart app > /dev/null 2>&1; then
        notify_alert "멈춘 앱을 다시 켰음"
    else
        notify_alert "멈춘 앱을 다시 켜지 못함"
    fi
    flock -u 8
}
if (( down )) && ! curl -fsS -m 10 -o /dev/null "$ALIVE_URL" 2> /dev/null; then
    hung=1
    [[ -f "$STATE_DIR/hung" ]] && hung=$(( $(cat "$STATE_DIR/hung") + 1 ))
    if (( hung == 2 )) && ! restart_app; then hung=1; fi
    echo "$hung" > "$STATE_DIR/hung"
else
    rm -f "$STATE_DIR/hung"
fi

stale=0
if (( ! down )) && grep -q '"stale":true' <<< "$status"; then
    stale=1
fi
check stale "$stale" 1 "데이터 멈춤: 26시간 넘게 성공한 수집이 없음" "데이터 갱신 복구"

usage=$(df -P / | awk 'NR == 2 { sub("%", "", $5); print $5 }')
disk=0
(( usage >= DISK_LIMIT )) && disk=1
check disk "$disk" 1 "디스크 사용량 ${usage}% (기준 ${DISK_LIMIT}%)" "디스크 사용량 ${usage}%로 내려옴"

# 백업 실패 알림은 backup.sh가 직접 보내서, cron이 빠졌거나 도중에 강제로 죽으면 오지 않는다.
# 그래서 끝까지 만들어진 백업 파일이 기준 시간 안에 있는지 밖에서 따로 본다.
backup=0
[[ -z "$(find "$BACKUP_DIR" -name 'trendtaker-*.sql.gz' -mmin "-$((BACKUP_MAX_HOURS * 60))" 2> /dev/null)" ]] && backup=1
check backup "$backup" 1 "백업 없음: ${BACKUP_MAX_HOURS}시간 안에 만들어진 백업 파일이 없음" "백업 복구: 새 백업 파일 확인"

# 메모리. 스왑 사용량은 한 번 밀려난 뒤 안 쓰여도 그대로 남아서, 그 숫자만으로는 지금 느린지 알 수 없다.
# 그래서 스왑에서 다시 읽어 오는 속도(pswpin 증가량)를 같이 본다. 이 값이 이어서 높으면 디스크를 기다리느라 응답이 느려진 상태다.
mem_available=$(awk '/^MemAvailable:/ { print int($2 / 1024) }' "$MEMINFO" 2> /dev/null)
swap_pct=$(awk '/^SwapTotal:/ { t = $2 } /^SwapFree:/ { f = $2 } END { print (t > 0) ? int((t - f) * 100 / t) : 0 }' "$MEMINFO" 2> /dev/null)
swapin_total=$(awk '$1 == "pswpin" { print $2 }' "$VMSTAT" 2> /dev/null)
mem_available=${mem_available:-0}
swap_pct=${swap_pct:-0}
swapin_total=${swapin_total:-0}

# 지난번에 본 누적값과 시각으로 그 사이의 초당 평균을 구한다. 처음이거나 재부팅으로 누적값이 줄었으면 0으로 본다.
now=$(date +%s)
swapin_rate=0
if [[ -f "$STATE_DIR/pswpin.last" ]]; then
    read -r last_total last_at < "$STATE_DIR/pswpin.last"
    if (( swapin_total >= last_total && now > last_at )); then
        swapin_rate=$(( (swapin_total - last_total) / (now - last_at) ))
    fi
fi
echo "$swapin_total $now" > "$STATE_DIR/pswpin.last"
log "memory: available ${mem_available}MB, swap used ${swap_pct}%, swap-in ${swapin_rate} pages/s"

low=0
(( mem_available < MEM_LIMIT )) && low=1
check memory "$low" 2 "메모리 부족: 여유 ${mem_available}MB가 20분째 기준(${MEM_LIMIT}MB) 아래" "메모리 여유 회복: ${mem_available}MB"

swap=0
(( swap_pct >= SWAP_LIMIT )) && swap=1
check swap "$swap" 1 "스왑 사용률 ${swap_pct}% (기준 ${SWAP_LIMIT}%)" "스왑 사용률 ${swap_pct}%로 내려옴"

# 배포나 수집 때 잠깐 몰리는 건 정상이라, 두 번 연속(약 20분) 높을 때만 알린다.
thrash=0
(( swapin_rate >= SWAPIN_LIMIT )) && thrash=1
check swapin "$thrash" 2 "스왑 읽기가 20분째 초당 ${swapin_rate}쪽 (기준 ${SWAPIN_LIMIT}쪽), 응답이 느려질 수 있음" "스왑 읽기 진정: 초당 ${swapin_rate}쪽"
