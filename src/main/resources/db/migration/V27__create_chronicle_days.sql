-- 연대기. 날마다 일간 순위 상위 리포를 그날 모습 그대로 굳혀 둔다.
-- 순위 저장분(ranking_store)은 40일 뒤에 지우고 스냅샷도 오래되면 주 단위로 줄이므로,
-- 지난달 순위는 나중에 다시 계산할 수 없다. 그래서 하루에 몇 줄만 따로 남긴다. 이 표는 지우지 않는다.
-- 리포 이름, 언어, 토픽은 그날 값을 같이 적는다. 나중에 이름이 바뀌거나 리포가 사라져도 그날 기록은 남는다.
CREATE TABLE chronicle_days
(
    day           DATE         NOT NULL,
    day_rank      INT          NOT NULL,
    repo_id       BIGINT       NOT NULL,
    full_name     VARCHAR(255) NOT NULL,
    stars         INT          NOT NULL,
    gained        INT          NOT NULL,
    language      VARCHAR(100) NULL,
    topics        TEXT         NULL,
    first_seen_on DATE         NULL,
    PRIMARY KEY (day, day_rank)
);
