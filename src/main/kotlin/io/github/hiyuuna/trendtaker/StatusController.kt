package io.github.hiyuuna.trendtaker

import io.github.hiyuuna.trendtaker.collect.CollectRun
import io.github.hiyuuna.trendtaker.collect.CollectRunRepository
import io.github.hiyuuna.trendtaker.collect.CollectStatus
import io.github.hiyuuna.trendtaker.collect.CompleteDay
import io.github.hiyuuna.trendtaker.repo.DayCount
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import io.github.hiyuuna.trendtaker.trend.TrendCache
import org.springframework.boot.info.BuildProperties
import org.springframework.cache.annotation.Cacheable
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

data class StatusResponse(
    val name: String,
    val version: String,
    val time: Instant,
    val lastCollect: LastCollect?,
    val freshness: Freshness,
)

data class LastCollect(
    val status: CollectStatus,
    val startedAt: Instant,
    val finishedAt: Instant?,
    val discovered: Int?,
    val tracked: Int?,
    val failed: Int?,
)

/** 수집 현황 화면용 실행 기록 한 줄. 오류 문구는 /status와 마찬가지로 내보내지 않는다. */
data class RunSummary(
    val status: CollectStatus,
    val startedAt: Instant,
    val finishedAt: Instant?,
    val tracked: Int?,
    val failed: Int?,
    val discovered: Int?,
    val failureRatio: Double?,
    val durationSeconds: Long?,
    // 같은 날 앞선 수집에서 이미 찍어 이번에 건너뛴 리포 수. 0보다 크면 재수집이다.
    val alreadyCaptured: Int? = null,
    // GitHub에 보낸 요청 수와 그중 304(바뀌지 않음) 수. 기록 전 수집은 null.
    val githubRequests: Int? = null,
    val githubNotModified: Int? = null,
)

data class Freshness(
    val dataDate: LocalDate?,
    val lastSuccessAt: Instant?,
    val stale: Boolean,
)

@RestController
class StatusController(
    private val collectRunRepository: CollectRunRepository,
    private val repoSnapshotRepository: RepoSnapshotRepository,
    private val buildProperties: BuildProperties?,
    private val completeDay: CompleteDay,
) {

    @GetMapping("/status")
    fun status(): StatusResponse {
        val now = Instant.now()
        return StatusResponse(
            name = "trendtaker",
            version = buildProperties?.version ?: "unknown",
            time = now,
            lastCollect = collectRunRepository.findTopByOrderByStartedAtDesc()?.toLastCollect(),
            freshness = freshness(now),
        )
    }

    /** 최근 14번의 수집 기록. 실패율과 걸린 시간을 같이 계산해 준다. */
    @GetMapping("/status/runs")
    fun runs(): List<RunSummary> = collectRunRepository.findTop14ByOrderByStartedAtDesc().map { it.toSummary() }

    /** 마지막 수집일부터 거슬러 90일 동안, 날짜마다 찍은 리포 수. 수집이 없으면 빈 목록. 수십만 줄을 세는 일이라 수집 한 번에 한 번만 센다. */
    @Cacheable(TrendCache.DAY_COUNTS, sync = true)
    @GetMapping("/status/days")
    fun days(): List<DayCount> {
        val latest = repoSnapshotRepository.findLatestCapturedOn() ?: return emptyList()
        return repoSnapshotRepository.countPerDaySince(latest.minusDays(DAYS_SHOWN - 1))
    }

    private fun CollectRun.toSummary(): RunSummary {
        // 오늘의 리포 보류 규칙과 같은 분모(이번에 가져온 것 + 실패 + 앞서 이미 찍은 것)로 보여 준다.
        val attempted = (tracked ?: 0) + (failed ?: 0) + (alreadyCaptured ?: 0)
        return RunSummary(
            status = status,
            startedAt = startedAt,
            finishedAt = finishedAt,
            tracked = tracked,
            failed = failed,
            discovered = discovered,
            failureRatio = if (attempted == 0) null else (failed ?: 0).toDouble() / attempted,
            durationSeconds = finishedAt?.let { Duration.between(startedAt, it).seconds },
            alreadyCaptured = alreadyCaptured,
            githubRequests = githubRequests,
            githubNotModified = githubNotModified,
        )
    }

    // 수집은 하루 한 번이라, 마지막 성공 후 STALE_AFTER가 지나면 갱신이 밀린 것으로 본다.
    private fun freshness(now: Instant): Freshness {
        val lastSuccess = collectRunRepository.findTopByStatusInOrderByStartedAtDesc(SUCCESS_STATUSES)
        val lastSuccessAt = lastSuccess?.let { it.finishedAt ?: it.startedAt }
        return Freshness(
            // 수집이 도는 동안이나 도중에 끊긴 날은 순위에 쓰지 않으므로, 화면이 실제로 보여 주는 날을 적는다.
            dataDate = completeDay.latest(),
            lastSuccessAt = lastSuccessAt,
            stale = lastSuccessAt == null || Duration.between(lastSuccessAt, now) > STALE_AFTER,
        )
    }

    private fun CollectRun.toLastCollect() =
        LastCollect(status, startedAt, finishedAt, discovered, tracked, failed)

    companion object {
        val STALE_AFTER: Duration = Duration.ofHours(26)
        const val DAYS_SHOWN = 90L
        private val SUCCESS_STATUSES = listOf(CollectStatus.SUCCEEDED, CollectStatus.PARTIAL)
    }
}
