#!/usr/bin/env bash
set -euo pipefail

# 운영자 전용: 공지, 건의와 Q&A, 리포 제보를 서버 안에서만 관리한다. 웹에는 관리 화면이 없다.
#   sudo deploy/community.sh notices                 공지 목록
#   sudo deploy/community.sh notice "제목" < 본문.txt  공지 올리기(본문은 표준 입력)
#   sudo deploy/community.sh notice-hide 3           공지 내리기
#   sudo deploy/community.sh inbox                   답 안 한 건의, 제보, 질문
#   sudo deploy/community.sh answer 12 < 답변.txt     답변 달기(공개 동의한 글은 이때 Q&A로 공개됨)
#   sudo deploy/community.sh hide 12                 글 숨기기(스팸, 개인정보가 섞인 글)
#   sudo deploy/community.sh requests                승인 기다리는 리포 제보(제보 많은 순)
#   sudo deploy/community.sh approve owner/name      리포 제보 승인(5분 안에 수집 대상에 들어감)
#   sudo deploy/community.sh reject owner/name       리포 제보 거절
# 사용자가 쓴 글이나 입력한 값은 16진수로 바꿔 SQL에 넣어서, 따옴표가 섞여도 SQL이 깨지거나 주입되지 않는다.
APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
COMPOSE=(docker compose -f "$APP_DIR/compose.prod.yaml")

run_sql() {
    # shellcheck disable=SC2016
    "${COMPOSE[@]}" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --default-character-set=utf8mb4 -t "$MYSQL_DATABASE"' <<< "$1"
}

hex() { printf '%s' "$1" | od -An -tx1 | tr -d ' \n'; }
text() { printf "CONVERT(UNHEX('%s') USING utf8mb4)" "$(hex "$1")"; }
need_id() { [[ "${1:-}" =~ ^[0-9]+$ ]] || { echo "번호를 넣어 주세요" >&2; exit 1; }; }
need_repo() { [[ "${1:-}" =~ ^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$ ]] || { echo "owner/name 형식으로 넣어 주세요" >&2; exit 1; }; }
read_body() {
    local body
    body="$(cat)"
    [[ -n "${body//[[:space:]]/}" ]] || { echo "본문을 표준 입력으로 넣어 주세요" >&2; exit 1; }
    printf '%s' "$body"
}

case "${1:-}" in
    notices)
        run_sql "SELECT id, published_at, hidden, title FROM notices ORDER BY published_at DESC LIMIT 20"
        ;;
    notice)
        [[ -n "${2:-}" ]] || { echo "제목을 넣어 주세요" >&2; exit 1; }
        body="$(read_body)"
        run_sql "INSERT INTO notices (title, body, published_at) VALUES ($(text "$2"), $(text "$body"), UTC_TIMESTAMP(6)); SELECT LAST_INSERT_ID() AS id"
        ;;
    notice-hide)
        need_id "${2:-}"
        run_sql "UPDATE notices SET hidden = TRUE WHERE id = $2; SELECT ROW_COUNT() AS hidden"
        ;;
    inbox)
        run_sql "SELECT id, created_at, kind, public_ok AS public, user_id IS NOT NULL AS member, LEFT(REPLACE(body, '\n', ' '), 120) AS body
                 FROM feedback WHERE answer IS NULL AND hidden = FALSE ORDER BY created_at LIMIT 50"
        ;;
    answer)
        need_id "${2:-}"
        body="$(read_body)"
        run_sql "UPDATE feedback SET answer = $(text "$body"), answered_at = UTC_TIMESTAMP(6) WHERE id = $2 AND hidden = FALSE;
                 SELECT id, public_ok AS shown_in_qna FROM feedback WHERE id = $2"
        ;;
    hide)
        need_id "${2:-}"
        run_sql "UPDATE feedback SET hidden = TRUE WHERE id = $2; SELECT ROW_COUNT() AS hidden"
        ;;
    requests)
        run_sql "SELECT full_name, requesters, first_requested_at FROM repo_requests WHERE status = 'pending' ORDER BY requesters DESC, first_requested_at LIMIT 50"
        ;;
    approve | reject)
        need_repo "${2:-}"
        status=$([[ "$1" == approve ]] && echo approved || echo rejected)
        run_sql "UPDATE repo_requests SET status = '$status', decided_at = UTC_TIMESTAMP(6) WHERE full_name = $(text "$2") AND status IN ('pending', 'failed'); SELECT ROW_COUNT() AS changed"
        ;;
    *)
        sed -n '4,13p' "$0" >&2
        exit 1
        ;;
esac
