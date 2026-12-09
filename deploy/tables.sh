# shellcheck shell=bash
# 백업, 복구 검증, Metabase 읽기 권한이 같이 쓰는 서비스 테이블 목록. 테이블을 추가하면 여기만 고친다.
# shellcheck disable=SC2034
TABLES=(repositories repo_topics repo_snapshots collect_runs collect_failures daily_picks star_history star_history_fills daily_visitors)
# 로그인 계정 테이블. 백업과 복구 검증에는 넣고, Metabase 읽기 권한(deploy/metabase/create-reader.sh)에는 넣지 않는다.
AUTH_TABLES=(users sessions saved_repos)
ALL_TABLES=("${TABLES[@]}" "${AUTH_TABLES[@]}")
