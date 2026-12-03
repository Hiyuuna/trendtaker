ALTER TABLE repositories
    ADD COLUMN pushed_at DATETIME(6) NULL AFTER created_at;
