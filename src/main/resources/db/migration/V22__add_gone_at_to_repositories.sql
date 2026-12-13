-- GitHub에서 리포를 찾을 수 없다고(404, 451, 차단) 마지막으로 확인한 시각. 찾을 수 있는 리포는 NULL.
-- 수집은 이 값이 일주일 안이면 그 리포에 요청을 보내지 않고, 일주일이 지나면 한 번 다시 확인한다.
-- 지난 순위와 오늘의 리포 기록이 옛 스냅샷을 가리키므로 리포 행은 지우지 않는다.
ALTER TABLE repositories
    ADD COLUMN gone_at DATETIME(6) NULL;
