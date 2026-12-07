CREATE TABLE daily_picks
(
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    picked_on   DATE        NOT NULL,
    repo_id     BIGINT      NOT NULL,
    source      VARCHAR(20) NOT NULL,
    source_rank INT         NOT NULL,
    stars       INT         NOT NULL,
    gained      INT         NOT NULL,
    usual_daily DOUBLE      NULL,
    ratio       DOUBLE      NULL,
    gained_7d   INT         NULL,
    description_ko TEXT     NULL,
    forks_gained    INT     NULL,
    forks_gained_7d INT     NULL,
    open_prs        INT     NULL,
    open_issues     INT     NULL,
    sponsors        INT     NULL,
    created_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pick_day (picked_on),
    UNIQUE KEY uk_pick_repo (repo_id),
    CONSTRAINT fk_pick_repo FOREIGN KEY (repo_id) REFERENCES repositories (id)
);
