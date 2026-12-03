CREATE TABLE collect_failures
(
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    run_id      BIGINT        NOT NULL,
    stage       VARCHAR(20)   NOT NULL,
    repo_id     BIGINT,
    status_code INT,
    error       VARCHAR(1000) NOT NULL,
    occurred_at DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    KEY idx_collect_failures_run_id (run_id),
    CONSTRAINT fk_collect_failures_run FOREIGN KEY (run_id) REFERENCES collect_runs (id)
);
