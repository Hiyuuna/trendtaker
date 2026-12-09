#!/usr/bin/env bash
set -euo pipefail

# Metabase가 쓸 읽기 전용 MySQL 계정을 만든다. 이미 있으면 지우고 다시 만들어 권한을 맞춘다.
# 서비스 테이블만 SELECT, 느린 쿼리 기록(mysql.slow_log)도 SELECT만 준다. 쓰기, 지우기는 할 수 없다.
#   sudo deploy/metabase/create-reader.sh
# 비밀번호는 .env.metabase의 METABASE_DB_PASSWORD에서 읽는다.
APP_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
COMPOSE=(docker compose -f "$APP_DIR/compose.prod.yaml")

if [[ -f "$APP_DIR/.env.metabase" ]]; then
    # shellcheck disable=SC1091
    source "$APP_DIR/.env.metabase"
fi
if [[ -z "${METABASE_DB_PASSWORD:-}" ]]; then
    echo ".env.metabase에 METABASE_DB_PASSWORD를 넣어 주세요." >&2
    exit 1
fi
if [[ ! "$METABASE_DB_PASSWORD" =~ ^[A-Za-z0-9_-]{16,}$ ]]; then
    echo "METABASE_DB_PASSWORD는 영문, 숫자, _, - 로 16자 이상이어야 합니다." >&2
    exit 1
fi

# 서비스 테이블(deploy/tables.sh의 TABLES)과 숫자만 담은 뷰(STATS_VIEWS)만 하나씩 허락한다. DB 전체에 주지 않아서
# 사용자 계정 같은 새 테이블은 여기 넣기 전까지 Metabase에서 보이지 않는다.
# shellcheck source=deploy/tables.sh
source "$APP_DIR/deploy/tables.sh"
grants=""
for table in "${TABLES[@]}" "${METRICS_TABLES[@]}" "${STATS_VIEWS[@]}"; do
    grants+="GRANT SELECT ON \`@DB@\`.\`$table\` TO 'metabase'@'%';"$'\n'
done

# 예전에 준 권한이 남지 않게 계정을 지우고 다시 만든다.
# 비밀번호를 명령줄에 남기지 않도록 SQL은 표준 입력으로 넘긴다.
# DB 이름은 컨테이너의 MYSQL_DATABASE를 그대로 쓴다(작은따옴표 안이라 컨테이너 안에서 풀린다).
# shellcheck disable=SC2016
"${COMPOSE[@]}" exec -T mysql sh -c 'sed "s/@DB@/$MYSQL_DATABASE/" | MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot' <<SQL
DROP USER IF EXISTS 'metabase'@'%';
CREATE USER 'metabase'@'%' IDENTIFIED BY '${METABASE_DB_PASSWORD}';
${grants}GRANT SELECT ON mysql.slow_log TO 'metabase'@'%';
FLUSH PRIVILEGES;
SQL

echo "읽기 전용 계정 metabase를 맞췄습니다. Metabase에서 호스트 mysql, 포트 3306으로 연결하세요."
