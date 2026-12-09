-- 로그인된 기기 목록에서 하나씩 로그아웃할 수 있게 세션마다 번호를 둔다. 토큰 해시는 화면에 내보내지 않는다.
-- 마지막으로 쓴 날짜만 남기고, 브라우저 종류나 IP 같은 기기 정보는 저장하지 않는다.
ALTER TABLE sessions
    ADD COLUMN id           BIGINT      NOT NULL AUTO_INCREMENT UNIQUE FIRST,
    ADD COLUMN last_used_at DATETIME(6) NULL;

ALTER TABLE users
    ADD COLUMN password_changed_at DATETIME(6) NULL;
