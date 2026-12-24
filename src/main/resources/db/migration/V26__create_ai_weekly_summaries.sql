-- 주간 리포트: 주간 상위 리포를 AI가 하나씩 풀어 쓴 글. 일주일에 한 번, 그 주 월요일 이후 첫 수집 뒤에 만든다.
-- ai_summaries는 리포 하나와 하루에 묶인 표라 주간 글을 넣을 수 없어서 따로 둔다.
-- ai_weekly_summaries: 한 주에 한 행. week_from, week_to는 글이 본 순위의 기간, intro는 그 주 흐름 한두 문장(검사에서 떨어지면 NULL).
CREATE TABLE ai_weekly_summaries
(
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    week_from  DATE         NOT NULL,
    week_to    DATE         NOT NULL,
    intro      VARCHAR(600) NULL,
    intro_en   VARCHAR(900) NULL,
    model      VARCHAR(100) NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_weekly_to (week_to)
);

-- ai_weekly_items: 그 주 리포트의 리포별 단락. weekly_rank는 그 주 순위, stars_gained는 그 주에 늘어난 별.
-- signals: 단락이 기댄 근거 이름(쉼표로 구분).
CREATE TABLE ai_weekly_items
(
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    weekly_id    BIGINT        NOT NULL,
    weekly_rank  INT           NOT NULL,
    repo_id      BIGINT        NOT NULL,
    stars_gained INT           NOT NULL,
    body         VARCHAR(900)  NOT NULL,
    body_en      VARCHAR(1400) NULL,
    signals      VARCHAR(500)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_weekly_item (weekly_id, repo_id),
    CONSTRAINT fk_ai_weekly_item_weekly FOREIGN KEY (weekly_id) REFERENCES ai_weekly_summaries (id),
    CONSTRAINT fk_ai_weekly_item_repo FOREIGN KEY (repo_id) REFERENCES repositories (id)
);
