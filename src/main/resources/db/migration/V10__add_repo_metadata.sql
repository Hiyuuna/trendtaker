ALTER TABLE repositories
    ADD COLUMN license VARCHAR(100) NULL AFTER archived,
    ADD COLUMN owner_type VARCHAR(20) NULL AFTER license,
    ADD COLUMN homepage VARCHAR(500) NULL AFTER owner_type,
    ADD COLUMN default_branch VARCHAR(255) NULL AFTER homepage,
    ADD COLUMN has_discussions BOOLEAN NULL AFTER default_branch;

ALTER TABLE repo_snapshots
    ADD COLUMN size_kb INT NULL AFTER watchers;
