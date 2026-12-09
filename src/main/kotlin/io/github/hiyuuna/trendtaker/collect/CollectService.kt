package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.alert.SlackNotifier
import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.GitHubRateLimitException
import io.github.hiyuuna.trendtaker.github.GitHubRepo
import io.github.hiyuuna.trendtaker.pick.DailyPickService
import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import io.github.hiyuuna.trendtaker.trend.TrendCache
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpStatusCodeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean

data class CollectResult(
    val discovered: Int,
    val tracked: Int,
    val failed: Int,
    val discoverError: String? = null,
    val stoppedByRateLimit: Boolean = false,
    val inactive: Int = 0,
)

@Service
class CollectService(
    private val gitHubClient: GitHubClient,
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
    private val rateLimitWaiter: RateLimitWaiter,
    private val collectRunRepository: CollectRunRepository,
    private val collectFailureRepository: CollectFailureRepository,
    private val trendCache: TrendCache,
    private val slackNotifier: SlackNotifier,
    private val dailyPickService: DailyPickService,
    @Value("\${collect.discover-pages:5}") private val discoverPages: Int,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val running = AtomicBoolean(false)

    fun collect(now: Instant = Instant.now()): CollectResult? {
        if (!running.compareAndSet(false, true)) return null
        // 실행 기록 저장이 실패해도 running이 풀리도록 바깥 try/finally로 감싼다.
        try {
            return collectOnce(now)
        } finally {
            running.set(false)
        }
    }

    private fun collectOnce(now: Instant): CollectResult {
        val run = collectRunRepository.save(CollectRun(startedAt = now))
        try {
            val today = LocalDate.ofInstant(now, ZoneOffset.UTC)

            val runId = run.id!!
            val discover = discover(runId, today, now)
            val track = track(runId, today, now)
            val result = CollectResult(
                discover.discovered, track.tracked, track.failed, discover.error, track.stoppedByRateLimit,
                track.inactive,
            )
            finish(run, result)
            report(result)
            // 수집 전 순위가 캐시에 남아 있으면 오늘의 리포를 옛 순위로 고를 수 있어서, 고르기 전에 비운다.
            trendCache.evictAll()
            pickIfReliable(result, now)
            return result
        } catch (e: Exception) {
            run.status = CollectStatus.FAILED
            run.finishedAt = Instant.now()
            run.error = shorten(e.message ?: e.javaClass.simpleName)
            collectRunRepository.save(run)
            slackNotifier.send("수집 실패: ${run.error}")
            throw e
        } finally {
            trendCache.evictAll()
        }
    }

    private class DiscoverResult(val discovered: Int, val error: String?)

    private fun discover(runId: Long, today: LocalDate, now: Instant): DiscoverResult {
        val query = "created:>${today.minusDays(DISCOVER_DAYS)} stars:>$DISCOVER_MIN_STARS"
        var discovered = 0
        for (page in 1..discoverPages) {
            try {
                val items = gitHubClient.searchRepositories(query, DISCOVER_PER_PAGE, page).items
                for (item in items) {
                    if (repoRepository.existsById(item.id)) continue
                    repoRepository.save(
                        Repo(
                            id = item.id,
                            fullName = item.fullName,
                            description = item.description,
                            language = item.language,
                            htmlUrl = item.htmlUrl,
                            topics = item.topics,
                            fork = item.fork,
                            archived = item.archived,
                            createdAt = item.createdAt,
                            pushedAt = item.pushedAt,
                            firstSeenAt = now,
                            updatedAt = now,
                        )
                    )
                    discovered++
                }
                if (items.size < DISCOVER_PER_PAGE) break
            } catch (e: Exception) {
                log.warn("discover failed on page {}", page, e)
                recordFailure(runId, CollectStage.DISCOVER, null, e)
                return DiscoverResult(discovered, e.message ?: e.javaClass.simpleName)
            }
        }
        return DiscoverResult(discovered, null)
    }

    private class TrackResult(
        var tracked: Int = 0,
        var failed: Int = 0,
        var inactive: Int = 0,
        var stoppedByRateLimit: Boolean = false,
    )

    private fun track(runId: Long, today: LocalDate, now: Instant): TrackResult {
        val result = TrackResult()
        for (repo in repoRepository.findAll()) {
            if (snapshotRepository.findByRepoIdAndCapturedOn(repo.id, today) != null) continue
            if (isInactive(repo, today, now)) {
                result.inactive++
                continue
            }
            try {
                val item = fetchRepository(repo.id) ?: continue

                repo.fullName = item.fullName
                repo.description = item.description
                repo.language = item.language
                repo.htmlUrl = item.htmlUrl
                repo.topics = item.topics
                repo.fork = item.fork
                repo.archived = item.archived
                repo.pushedAt = item.pushedAt
                repo.updatedAt = now
                repoRepository.save(repo)

                snapshotRepository.save(
                    RepoSnapshot(
                        repoId = repo.id,
                        capturedOn = today,
                        stars = item.stargazersCount,
                        forks = item.forksCount,
                        openIssues = item.openIssuesCount,
                        capturedAt = now,
                        watchers = item.subscribersCount,
                    )
                )
                result.tracked++
            } catch (e: GitHubRateLimitException) {
                log.warn("rate limit reached until {}, stopping track", e.resetAt)
                result.stoppedByRateLimit = true
                break
            } catch (e: Exception) {
                log.warn("track failed for repo {}", repo.id, e)
                recordFailure(runId, CollectStage.TRACK, repo.id, e)
                result.failed++
            }
        }
        return result
    }

    private fun isInactive(repo: Repo, today: LocalDate, now: Instant): Boolean {
        if (repo.firstSeenAt.isAfter(now.minus(Duration.ofDays(INACTIVE_DAYS)))) return false
        val before = snapshotRepository
            .findTopByRepoIdAndCapturedOnLessThanEqualOrderByCapturedOnDesc(repo.id, today.minusDays(INACTIVE_DAYS))
            ?: return false
        val latest = snapshotRepository.findTopByRepoIdOrderByCapturedOnDesc(repo.id) ?: return false
        return latest.stars <= before.stars
    }

    private fun fetchRepository(id: Long): GitHubRepo? {
        return try {
            gitHubClient.getRepository(id)
        } catch (e: GitHubRateLimitException) {
            if (!rateLimitWaiter.waitUntil(e.resetAt)) throw e
            gitHubClient.getRepository(id)
        }
    }

    private fun finish(run: CollectRun, result: CollectResult) {
        val clean = result.failed == 0 && result.discoverError == null && !result.stoppedByRateLimit
        run.status = if (clean) CollectStatus.SUCCEEDED else CollectStatus.PARTIAL
        run.finishedAt = Instant.now()
        run.discovered = result.discovered
        run.tracked = result.tracked
        run.failed = result.failed
        run.stoppedByRateLimit = result.stoppedByRateLimit
        run.error = result.discoverError?.let { shorten("discover: $it") }
        collectRunRepository.save(run)
    }

    private fun report(result: CollectResult) {
        val summary = "추적 ${result.tracked}개, 새로 발견 ${result.discovered}개, 실패 ${result.failed}개"
        val problems = listOfNotNull(
            result.discoverError?.let { "탐색 오류" },
            "API 한도로 중단".takeIf { result.stoppedByRateLimit },
        )
        if (result.failed == 0 && problems.isEmpty()) {
            slackNotifier.send("수집 완료: $summary")
        } else {
            slackNotifier.send("수집 일부 실패: $summary ${problems.joinToString(prefix = "(", postfix = ")")}".trim())
        }
    }

    // 데이터가 많이 빠진 수집으로 오늘의 리포를 고르면 하루 종일 틀린 리포가 걸린다.
    // 보류한 날은 같은 날 다시 수집해서 기준을 통과하면 그때 고르고, 아니면 그날은 비워 둔다.
    private fun pickIfReliable(result: CollectResult, now: Instant) {
        val reason = PickHoldRule.reason(result)
        if (reason == null) {
            dailyPickService.pickSafely(now)
            return
        }
        log.warn("daily pick held: {}", reason)
        slackNotifier.send("오늘의 리포 보류: $reason")
    }

    private fun recordFailure(runId: Long, stage: CollectStage, repoId: Long?, e: Exception) {
        try {
            collectFailureRepository.save(
                CollectFailure(
                    runId = runId,
                    stage = stage,
                    repoId = repoId,
                    statusCode = (e as? HttpStatusCodeException)?.statusCode?.value(),
                    error = shorten("${e.javaClass.simpleName}: ${e.message}"),
                    occurredAt = Instant.now(),
                )
            )
        } catch (saveError: Exception) {
            log.warn("failed to record collect failure", saveError)
        }
    }

    private fun shorten(message: String) = message.take(1000)

    companion object {
        private const val DISCOVER_DAYS = 30L
        private const val DISCOVER_MIN_STARS = 50
        private const val DISCOVER_PER_PAGE = 100
        private const val INACTIVE_DAYS = 30L
    }
}
