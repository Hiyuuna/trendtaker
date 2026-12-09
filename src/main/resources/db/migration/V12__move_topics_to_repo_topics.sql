-- 토픽을 JSON 배열 한 칸에 넣으면 제1정규형(원자값)을 어기고, 토픽별 집계를 SQL로 할 수 없다.
-- 리포-토픽 한 쌍을 한 행으로 옮기고, GitHub가 준 순서는 topic_order로 지킨다.
CREATE TABLE repo_topics
(
    repo_id     BIGINT       NOT NULL,
    topic_order INT          NOT NULL,
    topic       VARCHAR(100) NOT NULL,
    PRIMARY KEY (repo_id, topic_order),
    KEY idx_repo_topics_topic (topic),
    CONSTRAINT fk_repo_topics_repo FOREIGN KEY (repo_id) REFERENCES repositories (id) ON DELETE CASCADE
);

INSERT INTO repo_topics (repo_id, topic_order, topic)
SELECT r.id, jt.idx - 1, jt.topic
FROM repositories r,
     JSON_TABLE(r.topics, '$[*]' COLUMNS (idx FOR ORDINALITY, topic VARCHAR(100) PATH '$')) jt;

ALTER TABLE repositories DROP COLUMN topics;
