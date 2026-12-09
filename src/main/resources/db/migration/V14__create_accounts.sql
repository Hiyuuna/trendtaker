-- 로그인은 담아 둔 리포를 여러 기기에서 이어 보려고 만든다. 개인정보를 줄이려고 이메일, 전화번호, IP는 받지 않는다.
-- 아이디는 소문자로만 저장해서 대소문자가 다른 같은 아이디가 생기지 않게 한다.
CREATE TABLE users
(
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    username      VARCHAR(20)  NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    last_login_at DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username (username)
);

-- 로그인 토큰은 원문이 아니라 SHA-256 해시만 저장한다. DB가 새도 이 값으로는 로그인할 수 없다.
CREATE TABLE sessions
(
    token_hash BINARY(32)  NOT NULL,
    user_id    BIGINT      NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (token_hash),
    KEY idx_sessions_user (user_id),
    KEY idx_sessions_expires (expires_at),
    CONSTRAINT fk_sessions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

-- 아직 수집하지 않는 리포도 담을 수 있게 리포 번호가 아니라 이름으로 저장한다.
-- 기본 정렬 규칙이 대소문자를 구분하지 않아서 Octo/App과 octo/app은 같은 행이 된다.
CREATE TABLE saved_repos
(
    user_id   BIGINT       NOT NULL,
    full_name VARCHAR(140) NOT NULL,
    saved_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (user_id, full_name),
    CONSTRAINT fk_saved_repos_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);
