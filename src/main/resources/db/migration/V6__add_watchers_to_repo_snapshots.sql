ALTER TABLE repo_snapshots
    ADD COLUMN watchers INT NULL AFTER open_issues;
