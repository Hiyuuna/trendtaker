#!/usr/bin/env bash

# .env.alert에서 웹훅 주소를 읽는다. 없으면 빈 값.
_webhook() {
    local env_file="$APP_DIR/.env.alert"
    [[ -f "$env_file" ]] || return 0
    sed -n "s/^$1=//p" "$env_file" | head -n 1
}

_post() {
    local url=$1 text
    [[ -z "$url" ]] && return 0
    text=${2//\\/\\\\}
    text=${text//\"/\\\"}
    curl -fsS -m 10 -H 'Content-type: application/json' \
        --data "{\"text\":\"[trendtaker] $text\"}" "$url" > /dev/null || true
}

# 완료처럼 매일 오는 기록용 알림.
notify() {
    _post "$(_webhook SLACK_WEBHOOK_URL)" "$1"
}

# 실패, 롤백처럼 바로 봐야 하는 알림. 장애 채널 웹훅이 없으면 기본 웹훅으로 보낸다.
notify_alert() {
    local url
    url=$(_webhook SLACK_ALERT_WEBHOOK_URL)
    [[ -z "$url" ]] && url=$(_webhook SLACK_WEBHOOK_URL)
    _post "$url" "$1"
}
