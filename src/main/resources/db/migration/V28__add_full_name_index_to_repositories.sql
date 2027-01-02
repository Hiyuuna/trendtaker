-- 리포 상세, 기록, 분석, 리포 제보, 담은 리포 소식이 모두 이름으로 찾는데 인덱스가 없어 매번 표 전체를 훑었다.
-- 이름이 바뀐 리포와 새 리포가 잠깐 같은 이름을 가질 수 있어서 UNIQUE로 만들지 않는다.
ALTER TABLE repositories
    ADD INDEX idx_repositories_full_name (full_name);
