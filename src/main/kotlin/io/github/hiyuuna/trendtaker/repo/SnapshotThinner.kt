package io.github.hiyuuna.trendtaker.repo

import io.github.hiyuuna.trendtaker.collect.CollectFinishedEvent
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters

/**
 * 스냅샷은 리포마다 하루 한 줄씩 쌓여서, 리포가 늘수록 순위 쿼리가 읽는 행도 계속 늘어난다.
 * 최근 keepDays일은 날마다 그대로 두고(일간, 주간, 월간 순위와 스트릭, 상세 30일 순위가 쓴다),
 * 그보다 오래된 날짜는 리포마다 주에 한 줄(그 주의 마지막 스냅샷)만 남긴다. 별 추이 그래프는 주 단위로 남는다.
 * 지운 행은 되돌릴 수 없어서 기본은 꺼 두고(snapshot.thin.enabled=false), 백업 뒤에 켠다.
 */
@Component
class SnapshotThinner(
    private val snapshotRepository: RepoSnapshotRepository,
    @Value("\${snapshot.thin.enabled:false}") private val enabled: Boolean,
    @Value("\${snapshot.thin.keep-days:120}") private val keepDays: Long,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(CollectFinishedEvent::class)
    fun onCollectFinished() {
        if (!enabled) return
        try {
            // 수집과 순위는 모두 UTC 날짜를 쓴다. 서버 시간대가 달라도 같은 날짜를 보게 맞춘다.
            val deleted = thin(LocalDate.now(ZoneOffset.UTC))
            log.info("snapshot thinning deleted {} rows", deleted)
        } catch (e: Exception) {
            // 줄이기가 실패해도 데이터가 그대로 남을 뿐이라, 수집 뒤 다른 작업은 계속한다.
            log.warn("snapshot thinning failed: {}", e.message)
        }
    }

    /** today 기준 keepDays일보다 오래된, 다 지난 주들만 한 주씩 줄인다. 지운 행 수를 돌려준다. */
    fun thin(today: LocalDate): Int {
        val earliest = snapshotRepository.findEarliestCapturedOn() ?: return 0
        val cutoff = today.minusDays(keepDays)
        var start = earliest.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        var deleted = 0
        // 한 주씩 지워서 한 번에 큰 트랜잭션이 생기지 않게 한다. 기준일에 걸친 주는 건드리지 않는다.
        while (!start.plusWeeks(1).isAfter(cutoff)) {
            deleted += snapshotRepository.thinRange(start, start.plusWeeks(1))
            start = start.plusWeeks(1)
        }
        return deleted
    }
}
