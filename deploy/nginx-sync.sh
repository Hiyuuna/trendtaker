#!/usr/bin/env bash
set -euo pipefail

# 리포의 Nginx 설정(deploy/nginx/trendtaker.conf)과 서버에서 실제로 쓰는 설정을 비교한다.
# 서버에서 손으로 고친 뒤 리포에 옮기지 않으면, 서버를 다시 만들 때 그 설정이 사라진다.
#   sudo deploy/nginx-sync.sh            차이만 보여 준다(아무것도 바꾸지 않음)
#   sudo deploy/nginx-sync.sh --apply    리포 설정을 서버에 적용한다(백업, 문법 검사, 실패하면 되돌림)
# 서버 설정 위치가 다르면 NGINX_CONF로 바꾼다.
APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
REPO_CONF="$APP_DIR/deploy/nginx/trendtaker.conf"
NGINX_CONF="${NGINX_CONF:-/etc/nginx/sites-available/trendtaker.conf}"

if [[ ! -f "$NGINX_CONF" ]]; then
    echo "서버 설정이 없습니다: $NGINX_CONF (NGINX_CONF로 위치를 알려 주세요)" >&2
    exit 1
fi

if diff -u --label "서버 $NGINX_CONF" --label "리포 deploy/nginx/trendtaker.conf" "$NGINX_CONF" "$REPO_CONF"; then
    echo "서버와 리포의 Nginx 설정이 같습니다."
    exit 0
fi

if [[ "${1:-}" != --apply ]]; then
    echo
    echo "다릅니다. 서버 쪽이 맞으면 서버 파일을 리포에 옮겨 커밋하고, 리포 쪽이 맞으면 --apply로 적용하세요."
    exit 2
fi

backup="$NGINX_CONF.bak.$(date -u +%Y%m%d%H%M%S)"
cp -p "$NGINX_CONF" "$backup"
cp "$REPO_CONF" "$NGINX_CONF"
if nginx -t; then
    systemctl reload nginx
    echo "적용했습니다. 이전 설정: $backup"
else
    cp -p "$backup" "$NGINX_CONF"
    echo "문법 검사에 실패해 이전 설정으로 되돌렸습니다." >&2
    exit 1
fi
