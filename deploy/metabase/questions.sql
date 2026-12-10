-- Metabase에 "SQL 질문"으로 하나씩 붙여 넣어 대시보드를 만든다. 질문마다 위에 이름과 추천 그래프를 적었다.
-- 모두 SELECT만 쓰므로 읽기 전용 계정(metabase)으로 돈다. 날짜는 모두 UTC다.

-- ===== 1. 데이터 현황 =====

-- [1-1] 날마다 쌓인 수집 기록 수 (선 그래프)
SELECT captured_on AS day, COUNT(*) AS snapshots
FROM repo_snapshots
GROUP BY captured_on
ORDER BY captured_on;

-- [1-2] 날마다 새로 들어온 리포 수 (막대 그래프)
SELECT DATE(first_seen_at) AS day, COUNT(*) AS new_repos
FROM repositories
GROUP BY DATE(first_seen_at)
ORDER BY day;

-- [1-3] 가장 최근 수집 날의 언어별 리포 수, 상위 15개 (가로 막대)
SELECT COALESCE(r.language, '(없음)') AS language, COUNT(*) AS repos
FROM repo_snapshots s
JOIN repositories r ON r.id = s.repo_id
WHERE s.captured_on = (SELECT MAX(captured_on) FROM repo_snapshots)
GROUP BY COALESCE(r.language, '(없음)')
ORDER BY repos DESC
LIMIT 15;

-- [1-4] 많이 붙은 토픽, 상위 20개 (가로 막대)
SELECT topic, COUNT(*) AS repos
FROM repo_topics
GROUP BY topic
ORDER BY repos DESC
LIMIT 20;

-- [1-5] 라이선스, 소유자 종류 분포 (원형 또는 표)
SELECT COALESCE(license, '(없음)') AS license, COALESCE(owner_type, '(모름)') AS owner_type, COUNT(*) AS repos
FROM repositories
GROUP BY COALESCE(license, '(없음)'), COALESCE(owner_type, '(모름)')
ORDER BY repos DESC;

-- ===== 2. 수집 운영 =====

-- [2-1] 수집마다 걸린 시간(분)과 결과 (표, 최근 30번)
SELECT id, status, started_at,
       ROUND(TIMESTAMPDIFF(SECOND, started_at, finished_at) / 60, 1) AS minutes,
       discovered, tracked, already_captured, failed, stopped_by_rate_limit
FROM collect_runs
ORDER BY started_at DESC
LIMIT 30;

-- [2-2] 날마다 실패한 리포 수와 실패율 (선 그래프)
SELECT DATE(started_at) AS day,
       SUM(COALESCE(failed, 0)) AS failed,
       SUM(COALESCE(tracked, 0)) AS tracked,
       ROUND(100 * SUM(COALESCE(failed, 0)) / NULLIF(SUM(COALESCE(tracked, 0)) + SUM(COALESCE(failed, 0)), 0), 2) AS failed_pct
FROM collect_runs
GROUP BY DATE(started_at)
ORDER BY day;

-- [2-3] 최근 7일 실패 원인 (단계와 상태 코드별, 표)
SELECT stage, COALESCE(status_code, 0) AS status_code, COUNT(*) AS failures
FROM collect_failures
WHERE occurred_at >= UTC_TIMESTAMP() - INTERVAL 7 DAY
GROUP BY stage, COALESCE(status_code, 0)
ORDER BY failures DESC;

-- [2-4] API 한도에 걸려 멈춘 수집 횟수 (숫자 카드, 최근 30일)
SELECT COUNT(*) AS stopped_by_rate_limit
FROM collect_runs
WHERE stopped_by_rate_limit = TRUE
  AND started_at >= UTC_TIMESTAMP() - INTERVAL 30 DAY;

-- ===== 3. 데이터 품질 =====

-- [3-1] 어제는 찍혔는데 오늘은 빠진 리포 수 (숫자 카드). 0에서 멀어지면 수집이 놓치는 리포가 늘었다는 뜻
SELECT COUNT(*) AS missing_today
FROM repo_snapshots y
LEFT JOIN repo_snapshots t
       ON t.repo_id = y.repo_id
      AND t.captured_on = (SELECT MAX(captured_on) FROM repo_snapshots)
WHERE y.captured_on = (SELECT MAX(captured_on) FROM repo_snapshots) - INTERVAL 1 DAY
  AND t.id IS NULL;

-- [3-2] 하루 사이 별이 줄어든 기록 (표). 정상이어도 조금은 있다(별 취소). 크게 줄면 잘못 찍힌 값일 수 있다
SELECT r.full_name, p.captured_on AS before_day, p.stars AS before_stars, s.captured_on AS day, s.stars,
       s.stars - p.stars AS diff
FROM repo_snapshots s
JOIN repo_snapshots p ON p.repo_id = s.repo_id AND p.captured_on = s.captured_on - INTERVAL 1 DAY
JOIN repositories r ON r.id = s.repo_id
WHERE s.stars < p.stars
  AND s.captured_on >= (SELECT MAX(captured_on) FROM repo_snapshots) - INTERVAL 7 DAY
ORDER BY diff
LIMIT 50;

-- [3-3] 빈 값 비율 (표). 새로 받기 시작한 항목이 제대로 채워지는지 본다
SELECT COUNT(*) AS repos,
       ROUND(100 * SUM(language IS NULL) / COUNT(*), 1) AS language_null_pct,
       ROUND(100 * SUM(description IS NULL) / COUNT(*), 1) AS description_null_pct,
       ROUND(100 * SUM(license IS NULL) / COUNT(*), 1) AS license_null_pct,
       ROUND(100 * SUM(owner_type IS NULL) / COUNT(*), 1) AS owner_type_null_pct,
       ROUND(100 * SUM(pushed_at IS NULL) / COUNT(*), 1) AS pushed_at_null_pct
FROM repositories;

-- [3-4] 가장 최근 수집 날의 Watch, 크기 빈 값 비율 (표)
SELECT COUNT(*) AS snapshots,
       ROUND(100 * SUM(watchers IS NULL) / COUNT(*), 1) AS watchers_null_pct,
       ROUND(100 * SUM(size_kb IS NULL) / COUNT(*), 1) AS size_null_pct
FROM repo_snapshots
WHERE captured_on = (SELECT MAX(captured_on) FROM repo_snapshots);

-- [3-5] 별 추이를 채운 리포 수와 잘린(앞부분만 채운) 리포 수 (숫자 카드)
SELECT COUNT(*) AS filled, SUM(capped) AS capped, SUM(requests) AS requests
FROM star_history_fills;

-- ===== 4. DB 성능 =====

-- [4-1] 최근 7일 느린 쿼리(0.5초 이상) 모양별 횟수와 평균 시간 (표). 숫자와 문자열 값을 지워 같은 모양끼리 묶는다
SELECT LEFT(REGEXP_REPLACE(REGEXP_REPLACE(CONVERT(sql_text USING utf8mb4), '[0-9]+', 'N'), '\'[^\']*\'', 'S'), 120) AS shape,
       COUNT(*) AS times,
       ROUND(AVG(TIME_TO_SEC(query_time) + MICROSECOND(query_time) / 1000000), 3) AS avg_sec,
       ROUND(MAX(TIME_TO_SEC(query_time) + MICROSECOND(query_time) / 1000000), 3) AS max_sec,
       ROUND(AVG(rows_examined)) AS avg_rows
FROM mysql.slow_log
WHERE start_time >= NOW() - INTERVAL 7 DAY
GROUP BY shape
ORDER BY times DESC
LIMIT 20;

-- ===== 5. 방문 =====

-- [5-1] 날짜별 방문 탭 수와 최고 동시 접속 (선 그래프). 사람이 아니라 탭을 센 숫자다
SELECT day, visitors, peak_online
FROM daily_visitors
ORDER BY day;

-- ===== 6. 회원과 소통 (숫자만 담은 뷰) =====

-- [6-1] 전체 회원과 최근 활동 회원 (숫자 카드)
SELECT members, active_7d, active_30d FROM member_stats;

-- [6-2] 날짜별 가입 (막대 그래프)
SELECT day, signups FROM member_signups_daily ORDER BY day;

-- [6-3] 답 안 한 건의, Q&A 공개 수, 리포 제보 대기, 공지 수 (숫자 카드)
SELECT unanswered, feedback_total, qna_public, pending_requests, notices FROM community_stats;

-- ===== 7. 트래픽 =====

-- [7-1] 최근 24시간 1분별 초당 요청 수 (선 그래프)
SELECT minute, ROUND(SUM(requests) / 60, 2) AS rps
FROM request_stats
WHERE minute >= UTC_TIMESTAMP() - INTERVAL 1 DAY
GROUP BY minute
ORDER BY minute;

-- [7-2] 최근 24시간 오류율(%) (선 그래프). 5xx는 서버 문제, 4xx는 잘못된 요청이나 요청 제한
SELECT minute,
       ROUND(100 * SUM(errors_5xx) / SUM(requests), 2) AS error_5xx_pct,
       ROUND(100 * SUM(errors_4xx) / SUM(requests), 2) AS error_4xx_pct
FROM request_stats
WHERE minute >= UTC_TIMESTAMP() - INTERVAL 1 DAY
GROUP BY minute
ORDER BY minute;

-- [7-3] 최근 24시간 API 묶음별 요청 수와 가장 나빴던 p95, p99 (표). 느린 API를 찾는다
SELECT route, SUM(requests) AS requests, SUM(errors_5xx) AS errors_5xx, MAX(p95_ms) AS worst_p95_ms, MAX(p99_ms) AS worst_p99_ms
FROM request_stats
WHERE minute >= UTC_TIMESTAMP() - INTERVAL 1 DAY
GROUP BY route
ORDER BY requests DESC;

-- [7-4] 최근 90일 시간별 요청 수 (선 그래프). 7일 안쪽은 1분 기록을, 그 전은 합친 기록을 쓴다
SELECT DATE_FORMAT(minute, '%Y-%m-%d %H:00:00') AS hour, SUM(requests) AS requests
FROM request_stats
GROUP BY DATE_FORMAT(minute, '%Y-%m-%d %H:00:00')
UNION ALL
SELECT hour, SUM(requests)
FROM request_stats_hourly
WHERE hour >= UTC_TIMESTAMP() - INTERVAL 90 DAY
GROUP BY hour
ORDER BY hour;

-- ===== 8. 서버 자원 =====

-- [8-1] 최근 24시간 JVM 힙, CPU, DB 연결 풀 (선 그래프)
SELECT minute, heap_used_mb, heap_max_mb, ROUND(process_cpu, 1) AS cpu_pct, db_active, db_max, db_waiting
FROM system_stats
WHERE minute >= UTC_TIMESTAMP() - INTERVAL 1 DAY
ORDER BY minute;

-- [8-2] 최근 7일 1분마다 GC에 쓴 시간(ms)과 디스크 여유(MB) (선 그래프)
SELECT minute, gc_ms, disk_free_mb
FROM system_stats
WHERE minute >= UTC_TIMESTAMP() - INTERVAL 7 DAY
ORDER BY minute;
