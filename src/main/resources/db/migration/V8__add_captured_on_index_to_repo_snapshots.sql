ALTER TABLE repo_snapshots
    ADD INDEX idx_repo_snapshots_day_repo (captured_on, repo_id);
