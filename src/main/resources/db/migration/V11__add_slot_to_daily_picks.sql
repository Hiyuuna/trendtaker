-- 오늘의 리포를 하루 한 개에서 세 개(시간대별로 하나씩 공개)로 늘린다.
-- 기존 기록은 모두 첫 번째 몫(slot 1)이 된다.
ALTER TABLE daily_picks
    ADD COLUMN slot INT NOT NULL DEFAULT 1 AFTER picked_on,
    DROP INDEX uk_pick_day,
    ADD UNIQUE KEY uk_pick_day_slot (picked_on, slot);
