package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.pick.DailyPickRepository
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Component
class CollectScheduler(
    private val collectService: CollectService,
    private val collectRunRepository: CollectRunRepository,
    private val dailyPickRepository: DailyPickRepository,
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "\${collect.cron}", zone = "UTC")
    fun run() {
        log.info("collect started")
        collect()
    }

    // 오늘의 리포를 보류한 날은 그대로 비워 두지 않고, 정해진 시각에 한 번씩 다시 수집한다.
    // 이미 찍은 리포는 건너뛰므로 실패했던 리포만 다시 가져온다. 기준을 넘으면 그 수집에서 오늘의 리포를 고른다.
    @Scheduled(cron = "\${collect.retry-cron:0 5 1-3 * * *}", zone = "UTC")
    fun retry() {
        val now = Instant.now()
        val today = LocalDate.ofInstant(now, ZoneOffset.UTC)
        val last = collectRunRepository.findTopByOrderByStartedAtDesc()
        if (!needsRetry(last, today, dailyPickRepository.existsByPickedOn(today))) return
        log.info("collect retry started")
        collect()
    }

    private fun collect() {
        try {
            val result = collectService.collect()
            if (result == null) {
                log.warn("collect skipped: already running")
                return
            }
            log.info(
                "collect finished: discovered={}, searchCaptured={}, tracked={}, alreadyCaptured={}, inactive={}, goneSkipped={}, goneFound={}, failed={}, discoverError={}, stoppedByRateLimit={}",
                result.discovered, result.searchCaptured, result.tracked, result.alreadyCaptured, result.inactive, result.goneSkipped, result.goneFound,
                result.failed, result.discoverError, result.stoppedByRateLimit,
            )
        } catch (e: Exception) {
            log.error("collect failed", e)
        }
    }

    companion object {
        /**
         * 오늘 수집이 보류 기준에 걸렸고 오늘의 리포가 아직 없으면 다시 수집한다.
         * 전에는 수집했는데 오늘 기록이 아예 없으면 수집 시각에 앱이 꺼져 있던 것이다. 그날의 별 수는 나중에 다시 받을 수 없어서 이때도 수집한다.
         */
        fun needsRetry(last: CollectRun?, today: LocalDate, pickedToday: Boolean): Boolean {
            if (last == null || pickedToday) return false
            if (LocalDate.ofInstant(last.startedAt, ZoneOffset.UTC) != today) return true
            return PickHoldRule.reason(last) != null
        }
    }
}
