#!/usr/bin/env bash

notify() {
    local env_file="$APP_DIR/.env.alert" url="" text
    if [[ -f "$env_file" ]]; then
        url=$(sed -n 's/^SLACK_WEBHOOK_URL=//p' "$env_file" | head -n 1)
    fi
    [[ -z "$url" ]] && return 0
    text=${1//\\/\\\\}
    text=${text//\"/\\\"}
    curl -fsS -m 10 -H 'Content-type: application/json' \
        --data "{\"text\":\"[trendtaker] $text\"}" "$url" > /dev/null || true
}
