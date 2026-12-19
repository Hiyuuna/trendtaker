-- 순위 계산에 쓰는 후보(기준일 to와 비교일 from 사이 리포별 별 증가)를 저장해 둔다.
-- 재시작이나 캐시 비움 뒤에도 스냅샷 수만 행을 다시 읽지 않고 이 표만 읽는다.
-- ranking_store_runs 행이 있어야 그 구간의 후보가 다 저장된 것으로 본다.
CREATE TABLE ranking_store
(
    to_day          DATE   NOT NULL,
    from_day        DATE   NOT NULL,
    repo_id         BIGINT NOT NULL,
    stars           INT    NOT NULL,
    gained          INT    NOT NULL,
    forks_gained    INT    NOT NULL,
    issues_gained   INT    NOT NULL,
    watchers        INT    NULL,
    watchers_gained INT    NULL,
    PRIMARY KEY (to_day, from_day, repo_id)
);

CREATE TABLE ranking_store_runs
(
    to_day     DATE        NOT NULL,
    from_day   DATE        NOT NULL,
    repo_count INT         NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (to_day, from_day)
);
