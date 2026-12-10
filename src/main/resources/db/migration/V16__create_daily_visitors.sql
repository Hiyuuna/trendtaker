-- 날짜별 방문 규모. 누가 왔는지는 남기지 않고, 그날 방문한 탭 수와 가장 많았던 동시 접속 수 두 숫자만 저장한다.
CREATE TABLE daily_visitors
(
    day         DATE NOT NULL,
    visitors    INT  NOT NULL,
    peak_online INT  NOT NULL,
    PRIMARY KEY (day)
);
