-- 담은 리포에 나만 보는 메모. 남에게 보이지 않고, 리포를 빼거나 탈퇴하면 같은 행과 함께 지워진다.
ALTER TABLE saved_repos
    ADD COLUMN note VARCHAR(500) NULL;
