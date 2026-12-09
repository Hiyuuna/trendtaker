-- 처음 들어온 리포는 그날부터만 별 수가 쌓여서 그래프가 짧다. GitHub에서 별을 누른 시각을 받아
-- 과거 별 추이를 채운다. 직접 찍은 수집 기록(repo_snapshots)과 섞지 않으려고 따로 둔다.
CREATE TABLE star_history
(
    repo_id BIGINT NOT NULL,
    day     DATE   NOT NULL,
    stars   INT    NOT NULL,
    PRIMARY KEY (repo_id, day),
    CONSTRAINT fk_star_history_repo FOREIGN KEY (repo_id) REFERENCES repositories (id) ON DELETE CASCADE
);

-- 리포마다 한 번만 채운다. 언제 채웠는지, GitHub가 앞쪽 일부만 보여 줘서 잘렸는지 남긴다.
CREATE TABLE star_history_fills
(
    repo_id   BIGINT      NOT NULL PRIMARY KEY,
    filled_at DATETIME(6) NOT NULL,
    requests  INT         NOT NULL,
    capped    BOOLEAN     NOT NULL,
    CONSTRAINT fk_star_history_fills_repo FOREIGN KEY (repo_id) REFERENCES repositories (id) ON DELETE CASCADE
);
