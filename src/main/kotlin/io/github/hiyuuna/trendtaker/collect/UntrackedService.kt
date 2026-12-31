package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import io.github.hiyuuna.trendtaker.trend.TrendCache
import org.springframework.cache.annotation.Cacheable
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 마지막 수집일에 찍히지 않은 리포가 왜 빠졌는지.
 * QUIET: 기준 기간 동안 별이 기준보다 적게 늘어 수집이 쉬어 가는 리포(CollectService.isInactive, InactiveRule과 같은 규칙)
 * FAILED: 그날 수집에서 오류로 실패한 리포(collect_failures)
 * RATE_LIMITED: 그날 GitHub 한도에 걸려 수집이 멈춰서 차례가 오지 않은 리포
 * NEW: 그날 마지막 수집이 시작된 뒤에 목록에 들어와 아직 첫 수집 전인 리포(승인된 리포 제보 등)
 *
 * GitHub에서 더 찾을 수 없는 리포(삭제, 비공개 전환, 차단)는 그날 빠진 게 아니라 지금까지 쌓인 수라서 이유에 넣지 않고 gone으로 따로 센다.
 */
enum class UntrackedReason { QUIET, FAILED, RATE_LIMITED, NEW }

data class UntrackedCount(val reason: UntrackedReason, val count: Int)

data class UntrackedResponse(
    val day: LocalDate?,
    val repos: Int,
    val captured: Int,
    val reasons: List<UntrackedCount>,
    // GitHub에서 사라진 리포 수(지금까지 누적). 그날 빠진 리포와 섞으면 하루에 많이 빠진 것처럼 보여서 따로 둔다.
    val gone: Int = 0,
)

@Service
class UntrackedService(
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
    private val collectRunRepository: CollectRunRepository,
    private val collectFailureRepository: CollectFailureRepository,
    private val inactiveRule: InactiveRule,
    private val completeDay: CompleteDay,
) {

    // 저장된 리포 전체와 빠진 리포의 스냅샷을 훑는 계산이라, 수집이 끝날 때마다 한 번만 하고 캐시한다.
    @Cacheable(TrendCache.UNTRACKED, sync = true)
    fun untracked(): UntrackedResponse {
        // 수집이 도는 동안 오늘을 보면 아직 차례가 안 온 리포가 모두 빠진 것으로 보인다. 끝난 날을 본다.
        val day = completeDay.latest() ?: return UntrackedResponse(null, 0, 0, emptyList())
        val captured = snapshotRepository.findRepoIdsCapturedOn(day).toHashSet()
        val repos = repoRepository.findTrackingRows()
        val missing = repos.filter { it.id !in captured }

        // 수집 날짜는 UTC 기준이라, 그날 UTC 0시부터 다음 날 0시 전까지 시작한 실행을 본다(재수집 포함).
        val start = day.atStartOfDay(ZoneOffset.UTC).toInstant()
        val runs = collectRunRepository.findByStartedAtGreaterThanEqualAndStartedAtLessThan(start, start.plus(Duration.ofDays(1)))
        val failedIds = runs.mapNotNull { it.id }
            .flatMap { collectFailureRepository.findByRunIdOrderByIdAsc(it) }
            .filter { it.stage == CollectStage.TRACK }
            .mapNotNullTo(HashSet()) { it.repoId }
        val rateLimited = runs.any { it.stoppedByRateLimit == true }
        // 그날 마지막 수집이 시작된 뒤에 들어온 리포는 아직 차례가 없었다. 수집이 없었으면 그날이 끝난 시각으로 본다.
        val lastRunStart = runs.mapNotNull { it.startedAt }.maxOrNull() ?: start.plus(Duration.ofDays(1))

        val watchedSince = start.plus(Duration.ofDays(1)).minus(Duration.ofDays(inactiveRule.days))
        val ids = missing.map { it.id }
        val before = latestPerRepo(ids, day.minusDays(inactiveRule.days))
        val latest = latestPerRepo(ids, day)

        val reasons = missing.map { repo ->
            reasonOf(
                failed = repo.id in failedIds,
                rateLimited = rateLimited,
                watchedLongEnough = !repo.firstSeenAt.isAfter(watchedSince),
                addedAfterRun = repo.firstSeenAt.isAfter(lastRunStart),
                gone = repo.goneAt != null,
                old = before[repo.id],
                current = latest[repo.id],
                day = day,
                minGain = inactiveRule.minGain,
            )
        }
        val counts = reasons.filterNotNull().groupingBy { it }.eachCount()

        return UntrackedResponse(
            day = day,
            repos = repos.size,
            captured = captured.size,
            reasons = UntrackedReason.entries.map { UntrackedCount(it, counts[it] ?: 0) },
            gone = reasons.count { it == null },
        )
    }

    private fun latestPerRepo(ids: List<Long>, day: LocalDate): Map<Long, RepoSnapshot> =
        ids.chunked(ID_CHUNK)
            .flatMap { snapshotRepository.findLatestPerRepoAtOrBefore(it, day) }
            .associateBy { it.repoId }

    companion object {
        private const val ID_CHUNK = 1000

        /**
         * 빠진 리포 하나의 이유. null이면 GitHub에서 사라진 리포다.
         * 실패 기록이 가장 확실하므로 먼저 보고, 사라짐, 첫 수집 전, 쉬어 가는 리포, 한도 순서로 본다.
         * 사라졌다고 기록되지 않았는데 이유도 없는 리포는 수집이 404를 받고 건너뛴 경우라서(gone_at을 넣기 전 기록 포함) 사라짐으로 본다.
         */
        fun reasonOf(
            failed: Boolean,
            rateLimited: Boolean,
            watchedLongEnough: Boolean,
            addedAfterRun: Boolean,
            gone: Boolean,
            old: RepoSnapshot?,
            current: RepoSnapshot?,
            day: LocalDate,
            minGain: Int = 1,
        ): UntrackedReason? = when {
            failed -> UntrackedReason.FAILED
            gone -> null
            addedAfterRun -> UntrackedReason.NEW
            watchedLongEnough && CollectService.isInactive(old, current, day, minGain) -> UntrackedReason.QUIET
            rateLimited -> UntrackedReason.RATE_LIMITED
            else -> null
        }
    }
}

@RestController
class UntrackedController(private val untrackedService: UntrackedService) {

    /** 마지막 수집일에 빠진 리포를 이유별로 센다. 리포 이름은 내보내지 않는다. */
    @GetMapping("/status/untracked")
    fun untracked(): UntrackedResponse = untrackedService.untracked()
}
