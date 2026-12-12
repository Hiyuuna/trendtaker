-- 수집 한 번에 GitHub에 보낸 요청 수와 그중 304(바뀌지 않음) 응답 수. ETag 캐시가 한도를 얼마나 아끼는지 본다.
-- 기존 행은 NULL로 남는다(기록하기 전 수집).
ALTER TABLE collect_runs
    ADD COLUMN github_requests INT NULL,
    ADD COLUMN github_not_modified INT NULL;
