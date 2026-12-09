-- 운영자 대시보드(Metabase)용 숫자만 담은 뷰. Metabase 계정은 계정, 건의 테이블을 직접 읽을 수 없고 이 뷰만 읽는다.
-- 아이디, 비밀번호 해시, 글 내용 같은 개별 정보는 뷰에 없다.
CREATE VIEW member_stats AS
SELECT COUNT(*)                                                    AS members,
       COALESCE(SUM(last_login_at >= UTC_TIMESTAMP() - INTERVAL 7 DAY), 0)  AS active_7d,
       COALESCE(SUM(last_login_at >= UTC_TIMESTAMP() - INTERVAL 30 DAY), 0) AS active_30d
FROM users;

CREATE VIEW member_signups_daily AS
SELECT DATE(created_at) AS day, COUNT(*) AS signups
FROM users
GROUP BY DATE(created_at);

CREATE VIEW community_stats AS
SELECT (SELECT COUNT(*) FROM feedback WHERE answer IS NULL AND hidden = FALSE)   AS unanswered,
       (SELECT COUNT(*) FROM feedback)                                            AS feedback_total,
       (SELECT COUNT(*) FROM feedback WHERE answer IS NOT NULL AND public_ok = TRUE AND hidden = FALSE) AS qna_public,
       (SELECT COUNT(*) FROM repo_requests WHERE status = 'pending')              AS pending_requests,
       (SELECT COUNT(*) FROM notices WHERE hidden = FALSE)                        AS notices;
