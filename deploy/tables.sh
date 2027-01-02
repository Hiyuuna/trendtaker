# shellcheck shell=bash
# 백업, 복구 검증, Metabase 읽기 권한이 같이 쓰는 서비스 테이블 목록. 테이블을 추가하면 여기만 고친다.
# shellcheck disable=SC2034
TABLES=(repositories repo_topics repo_snapshots collect_runs collect_failures daily_picks star_history star_history_fills daily_visitors ai_summaries ai_weekly_summaries ai_weekly_items chronicle_days)
# 계정과 사용자가 쓴 글이 든 테이블. 백업과 복구 검증에는 넣고, Metabase 읽기 권한(deploy/metabase/create-reader.sh)에는 넣지 않는다.
AUTH_TABLES=(users sessions saved_repos notices feedback repo_requests)
ALL_TABLES=("${TABLES[@]}" "${AUTH_TABLES[@]}")
# Metabase가 읽는 숫자 뷰(V18). 계정, 건의 테이블 대신 이 뷰만 읽게 한다.
STATS_VIEWS=(member_stats member_signups_daily community_stats)
# 1분마다 쌓이는 지표 테이블(V19). 백업 파일에는 들어가지만, 덤프와 행 수 세기 사이에도 계속 늘어서 행 수 검증에서는 뺀다.
# Metabase는 읽을 수 있다.
METRICS_TABLES=(request_stats request_stats_hourly system_stats)
# 미리 계산해 둔 순위(V24). 백업 파일에는 들어가지만 스냅샷에서 다시 계산할 수 있어서 검증하지 않는다.
DERIVED_TABLES=(ranking_store ranking_store_runs)
