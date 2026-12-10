-- Prometheus 없이 운영 지표를 Metabase로 보려고, 앱이 1분마다 집계한 숫자를 저장한다.
-- 1분 단위는 7일, 1시간 단위는 90일, 자원 지표는 30일만 남긴다(MetricsRetention).

-- API 묶음별 1분 요청 수, 오류 수, 응답 시간(밀리초). 요청한 사람에 대한 정보는 없다.
CREATE TABLE request_stats
(
    minute     DATETIME    NOT NULL,
    route      VARCHAR(40) NOT NULL,
    requests   INT         NOT NULL,
    errors_4xx INT         NOT NULL,
    errors_5xx INT         NOT NULL,
    p50_ms     INT         NOT NULL,
    p95_ms     INT         NOT NULL,
    p99_ms     INT         NOT NULL,
    max_ms     INT         NOT NULL,
    PRIMARY KEY (minute, route)
);

-- 7일이 지난 1분 기록을 1시간으로 합친 것. 백분위는 그 시간에서 가장 나빴던 1분의 값이다.
CREATE TABLE request_stats_hourly
(
    hour       DATETIME    NOT NULL,
    route      VARCHAR(40) NOT NULL,
    requests   INT         NOT NULL,
    errors_4xx INT         NOT NULL,
    errors_5xx INT         NOT NULL,
    p95_ms     INT         NOT NULL,
    p99_ms     INT         NOT NULL,
    max_ms     INT         NOT NULL,
    PRIMARY KEY (hour, route)
);

-- 1분마다 잰 서버 자원. 없는 값(이 JVM에서 못 읽는 값)은 NULL.
CREATE TABLE system_stats
(
    minute         DATETIME NOT NULL,
    heap_used_mb   INT      NOT NULL,
    heap_max_mb    INT      NOT NULL,
    gc_ms          INT      NOT NULL,
    process_cpu    DOUBLE   NULL,
    system_load    DOUBLE   NULL,
    disk_free_mb   BIGINT   NOT NULL,
    threads        INT      NOT NULL,
    db_active      INT      NULL,
    db_idle        INT      NULL,
    db_max         INT      NULL,
    db_waiting     INT      NULL,
    PRIMARY KEY (minute)
);
