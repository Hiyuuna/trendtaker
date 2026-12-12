package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 마지막 수집일에 찍히지 않은 리포가 왜 빠졌는지.
 * QUIET: 30일 동안 별이 늘지 않아 수집이 쉬어 가는 리포(CollectService.isInactive와 같은 규칙)
 * FAILED: 그날 수집에서 오류로 실패한 리포(collect_failures)
 * RATE_LIMITED: 그날 GitHub 한도에 걸려 수집이 멈춰서 차례가 오지 않은 리포
 * GONE: GitHub에서 더 찾을 수 없는 리포(삭제, 비공개 전환, 차단). 수집은 이런 리포를 실패로 세지 않고 건너뛴다.
 */
enum class UntrackedReason { QUIET, FAILED, RATE_LIMITED, GONE }

data class UntrackedCount(val reason: UntrackedReason, val count: Int)

data class UntrackedResponse(
    val day: LocalDate?,
    val repos: Int,
    val captured: Int,
    val reasons: List<UntrackedCount>,
)

@Service
class UntrackedService(
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
    private val collectRunRepository: CollectRunRepository,
    private val collectFailureRepository: CollectFailureRepository,
) {

    fun untracked(): UntrackedResponse {
        val day = snapshotRepository.findLatestCapturedOn() ?: return UntrackedResponse(null, 0, 0, emptyList())
        val captured = snapshotRepository.findRepoIdsCapturedOn(day).toHashSet()
        val repos = repoRepository.findAll()
        val missing = repos.filter { it.id !in captured }

        // 수집 날짜는 UTC 기준이라, 그날 UTC 0시부터 다음 날 0시 전까지 시작한 실행을 본다(재수집 포함).
        val start = day.atStartOfDay(ZoneOffset.UTC).toInstant()
        val runs = collectRunRepository.findByStartedAtGreaterThanEqualAndStartedAtLessThan(start, start.plus(Duration.ofDays(1)))
        val failedIds = runs.mapNotNull { it.id }
            .flatMap { collectFailureRepository.findByRunIdOrderByIdAsc(it) }
            .filter { it.stage == CollectStage.TRACK }
            .mapNotNullTo(HashSet()) { it.repoId }
        val rateLimited = runs.any { it.stoppedByRateLimit == true }

        val watchedSince = start.plus(Duration.ofDays(1)).minus(Duration.ofDays(CollectService.INACTIVE_DAYS))
        val ids = missing.map { it.id }
        val before = latestPerRepo(ids, day.minusDays(CollectService.INACTIVE_DAYS))
        val latest = latestPerRepo(ids, day)

        val counts = missing.groupingBy { repo ->
            reasonOf(
                failed = repo.id in failedIds,
                rateLimited = rateLimited,
                watchedLongEnough = !repo.firstSeenAt.isAfter(watchedSince),
                old = before[repo.id],
                current = latest[repo.id],
                day = day,
            )
        }.eachCount()

        return UntrackedResponse(
            day = day,
            repos = repos.size,
            captured = captured.size,
            reasons = UntrackedReason.entries.map { UntrackedCount(it, counts[it] ?: 0) },
        )
    }

    private fun latestPerRepo(ids: List<Long>, day: LocalDate): Map<Long, RepoSnapshot> =
        ids.chunked(ID_CHUNK)
            .flatMap { snapshotRepository.findLatestPerRepoAtOrBefore(it, day) }
            .associateBy { it.repoId }

    companion object {
        private const val ID_CHUNK = 1000

        /** 빠진 리포 하나의 이유. 실패 기록이 가장 확실하므로 먼저 보고, 쉬어 가는 리포, 한도, 사라짐 순서로 본다. */
        fun reasonOf(
            failed: Boolean,
            rateLimited: Boolean,
            watchedLongEnough: Boolean,
            old: RepoSnapshot?,
            current: RepoSnapshot?,
            day: LocalDate,
        ): UntrackedReason = when {
            failed -> UntrackedReason.FAILED
            watchedLongEnough && CollectService.isInactive(old, current, day) -> UntrackedReason.QUIET
            rateLimited -> UntrackedReason.RATE_LIMITED
            else -> UntrackedReason.GONE
        }
    }
}

@RestController
class UntrackedController(private val untrackedService: UntrackedService) {

    /** 마지막 수집일에 빠진 리포를 이유별로 센다. 리포 이름은 내보내지 않는다. */
    @GetMapping("/status/untracked")
    fun untracked(): UntrackedResponse = untrackedService.untracked()
}
