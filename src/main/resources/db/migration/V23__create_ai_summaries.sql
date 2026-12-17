-- 일간 상위 리포와 오늘의 리포가 왜 떴는지에 대한 AI 요약. 하루 한 번 수집 뒤에 만들고, 화면은 저장된 것만 보여 준다.
-- signals: 요약이 기댄 근거 이름(쉼표로 구분). model: 요약을 쓴 모델.
-- visible_from: 아직 공개되지 않은 오늘의 리포는 이 시각 전에는 내보내지 않는다. 일간 순위에 든 리포는 NULL(바로 공개).
CREATE TABLE ai_summaries
(
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    repo_id       BIGINT        NOT NULL,
    summarized_on DATE          NOT NULL,
    summary       VARCHAR(600)  NOT NULL,
    signals       VARCHAR(500)  NOT NULL,
    model         VARCHAR(100)  NOT NULL,
    created_at    DATETIME(6)   NOT NULL,
    visible_from  DATETIME(6)   NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_summary_repo_day (repo_id, summarized_on),
    KEY idx_ai_summary_day (summarized_on),
    CONSTRAINT fk_ai_summary_repo FOREIGN KEY (repo_id) REFERENCES repositories (id)
);
