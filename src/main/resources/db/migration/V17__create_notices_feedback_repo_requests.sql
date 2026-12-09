-- 공지는 운영자만 쓴다. 웹에는 쓰는 길이 없고 서버 안 스크립트(deploy/community.sh)로만 올리고 내린다.
CREATE TABLE notices
(
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    title        VARCHAR(100) NOT NULL,
    body         TEXT         NOT NULL,
    published_at DATETIME(6)  NOT NULL,
    hidden       BOOLEAN      NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    KEY idx_notices_published (published_at)
);

-- 건의, 제보, 질문. 운영자만 본다. 보낸 사람이 공개에 동의한 글은 운영자가 답하면 Q&A로 공개된다.
-- 보낸 사람의 IP나 기기 정보는 저장하지 않는다. 로그인한 사람이 보내면 자기 글과 답을 볼 수 있게 사용자 번호만 남긴다.
CREATE TABLE feedback
(
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    kind        VARCHAR(20) NOT NULL,
    body        TEXT        NOT NULL,
    public_ok   BOOLEAN     NOT NULL,
    user_id     BIGINT      NULL,
    created_at  DATETIME(6) NOT NULL,
    answer      TEXT        NULL,
    answered_at DATETIME(6) NULL,
    hidden      BOOLEAN     NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    KEY idx_feedback_answered (answered_at),
    KEY idx_feedback_user (user_id),
    CONSTRAINT fk_feedback_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

-- 수집해 달라는 리포 제보. 자유 글 없이 리포 이름만 받는다. 운영자가 승인하면 다음 수집부터 순위 후보가 된다.
CREATE TABLE repo_requests
(
    full_name          VARCHAR(140) NOT NULL,
    repo_id            BIGINT       NOT NULL,
    requesters         INT          NOT NULL,
    first_requested_at DATETIME(6)  NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    decided_at         DATETIME(6)  NULL,
    PRIMARY KEY (full_name),
    KEY idx_repo_requests_status (status)
);
