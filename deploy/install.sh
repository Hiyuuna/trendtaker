#!/usr/bin/env bash
set -euo pipefail

# 새 서버(또는 다시 만든 서버)에서 리포를 받은 뒤 한 번 실행한다. 여러 번 실행해도 결과는 같다.
# cron, 백업과 배포 상태 폴더, 스크립트 실행 권한, 설정 파일 권한을 리포 기준으로 맞춘다.
# 이미 있는 cron이 리포와 다르면 덮어쓰지 않고 차이만 보여 준다(FORCE=1이면 덮어씀).
APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
PREFIX=${PREFIX:-}
CRON_DIR="$PREFIX/etc/cron.d"
FORCE=${FORCE:-0}

if [[ -z "$PREFIX" && $EUID -ne 0 ]]; then
    echo "sudo로 실행하세요: sudo $0" >&2
    exit 1
fi

for cmd in docker curl flock; do
    command -v "$cmd" > /dev/null || echo "확인 필요: $cmd 가 없음"
done
docker compose version > /dev/null 2>&1 || echo "확인 필요: docker compose 플러그인이 없음"

for dir in /var/backups/trendtaker /var/lib/trendtaker-deploy /var/lib/trendtaker-watchdog; do
    install -d -m 700 "$PREFIX$dir"
done

chmod +x "$APP_DIR"/deploy/*.sh "$APP_DIR"/scripts/*.sh

mkdir -p "$CRON_DIR"
for template in "$APP_DIR"/deploy/cron/*; do
    name=$(basename "$template")
    target="$CRON_DIR/$name"
    wanted=$(sed "s#@APP_DIR@#$APP_DIR#g" "$template")
    if [[ -f "$target" && "$(cat "$target")" != "$wanted" && "$FORCE" != 1 ]]; then
        echo "다름, 건너뜀: $target (리포 기준으로 바꾸려면 FORCE=1)"
        diff <(cat "$target") <(echo "$wanted") || true
        continue
    fi
    echo "$wanted" > "$target"
    chmod 640 "$target"
    echo "설치: $target"
done

# .env 계열은 비밀번호와 토큰이 들어 있어 주인만 읽게 한다.
for file in .env .env.alert .env.backup .env.deploy .env.metabase; do
    if [[ -f "$APP_DIR/$file" ]]; then
        chmod 600 "$APP_DIR/$file"
    elif [[ "$file" == .env ]]; then
        echo "없음: $APP_DIR/.env (필수, .env.example 참고)"
    else
        echo "없음: $APP_DIR/$file (선택, .env.example 참고)"
    fi
done

echo "끝. Nginx와 인증서는 따로 설정합니다(deploy/nginx)."
