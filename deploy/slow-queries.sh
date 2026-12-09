#!/usr/bin/env bash
set -euo pipefail

# mysql.slow_log에 쌓인 느린 쿼리(0.5초 이상)를 모아 본다.
# 같은 모양의 쿼리는 숫자, 문자열 값을 지워 하나로 묶고, 횟수와 평균, 최대 시간, 읽은 행 수로 보여 준다.
#   sudo deploy/slow-queries.sh          최근 7일
#   sudo deploy/slow-queries.sh 30       최근 30일
#   sudo deploy/slow-queries.sh --clear  다 본 기록 비우기
APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
COMPOSE=(docker compose -f "$APP_DIR/compose.prod.yaml")

run_sql() {
    "${COMPOSE[@]}" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot -t -e "$1"' sh "$1"
}

if [[ "${1:-}" == --clear ]]; then
    run_sql "TRUNCATE TABLE mysql.slow_log"
    echo "느린 쿼리 기록을 비웠습니다."
    exit 0
fi

days=${1:-7}
if [[ ! "$days" =~ ^[0-9]+$ ]]; then
    echo "사용법: $0 [일수] | --clear" >&2
    exit 1
fi

run_sql "
SELECT COUNT(*) AS times,
       ROUND(AVG(sec), 2) AS avg_s,
       ROUND(MAX(sec), 2) AS max_s,
       ROUND(AVG(rows_examined)) AS avg_rows,
       LEFT(shape, 160) AS query
FROM (
    SELECT TIME_TO_SEC(query_time) + MICROSECOND(query_time) / 1000000 AS sec, rows_examined,
           REGEXP_REPLACE(REGEXP_REPLACE(CONVERT(sql_text USING utf8mb4), '''[^'']*''', '?'), '[0-9]+', 'N') AS shape
    FROM mysql.slow_log
    WHERE start_time >= NOW() - INTERVAL $days DAY
) s
GROUP BY shape
ORDER BY SUM(sec) DESC
LIMIT 20"
