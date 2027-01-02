package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.alert.SlackNotifier
import io.github.hiyuuna.trendtaker.algo.CollectPriority
import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.GitHubRateLimitException
import io.github.hiyuuna.trendtaker.github.GitHubRepo
import io.github.hiyuuna.trendtaker.pick.DailyPickService
import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import io.github.hiyuuna.trendtaker.trend.RankingStore
import io.github.hiyuuna.trendtaker.trend.TrendCache
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpStatusCodeException
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/** 수집이 끝났다는 알림. 성공, 일부 실패, 예외 모두 보낸다. 검색 색인처럼 수집 뒤에 다시 만들 것들이 받는다. */
class CollectFinishedEvent

data class CollectResult(
    val discovered: Int,
    val tracked: Int,
    val failed: Int,
    val discoverError: String? = null,
    val stoppedByRateLimit: Boolean = false,
    val inactive: Int = 0,
    // 같은 날 앞선 수집에서 이미 스냅샷을 찍어 이번에 건너뛴 리포 수. 재수집의 실패율을 하루 전체 기준으로 보려고 센다.
    val alreadyCaptured: Int = 0,
    // GitHub에서 사라진 리포 중 일주일 안에 확인해서 이번에 요청하지 않은 수와, 이번에 새로 사라진 걸 확인한 수.
    val goneSkipped: Int = 0,
    val goneFound: Int = 0,
    // 탐색 검색 결과로 바로 찍은 리포 수. 이 리포들은 추적에서 따로 요청하지 않는다.
    val searchCaptured: Int = 0,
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
    private val rankingStore: RankingStore,
    private val inactiveRule: InactiveRule,
    private val slackNotifier: SlackNotifier,
    private val dailyPickService: DailyPickService,
    private val eventPublisher: ApplicationEventPublisher,
    private val tx: TransactionTemplate,
    @Value("\${collect.discover-pages:10}") private val discoverPages: Int,
    // GitHub 검색은 검색어 하나에 결과를 1,000개까지만 준다. 기간을 이 일수씩 나눠 따로 검색해 그 한도를 넘는다.
    @Value("\${collect.discover-window-days:3}") private val discoverWindowDays: Int,
    // 검색 결과에 이미 별, 포크, 이슈 수가 있어서 그날 스냅샷으로 바로 쓴다. 끄면 예전처럼 리포마다 다시 요청한다.
    @Value("\${collect.search-snapshot:true}") private val searchSnapshot: Boolean,
    // 검색 API는 분당 30번이라 요청 사이를 띄운다.
    @Value("\${collect.search-delay-ms:2000}") private val searchDelayMs: Long,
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
            eventPublisher.publishEvent(CollectFinishedEvent())
        }
    }

    private fun collectOnce(now: Instant): CollectResult {
        val run = collectRunRepository.save(CollectRun(startedAt = now))
        val startedNanos = System.nanoTime()
        // 같은 시간에 리포 제보 확인 같은 다른 요청이 섞일 수 있지만, 수집 요청 수천 개에 비하면 작아서 그대로 센다.
        val requestsBefore = gitHubClient.requestCount()
        val notModifiedBefore = gitHubClient.notModifiedCount()
        try {
            val today = LocalDate.ofInstant(now, ZoneOffset.UTC)

            val runId = run.id!!
            val discover = discover(runId, today, now)
            val track = track(runId, today, now)
            val result = CollectResult(
                // 검색 결과로 찍은 리포도 이번 실행이 찍은 것이라 tracked에 더하고, "이미 수집"(같은 날 앞선 실행)에서는 뺀다.
                discover.discovered, track.tracked + discover.captured, track.failed, discover.error, track.stoppedByRateLimit,
                track.inactive, track.alreadyCaptured - discover.captured, track.goneSkipped, track.goneFound, discover.captured,
            )
            run.githubRequests = (gitHubClient.requestCount() - requestsBefore).toInt()
            run.githubNotModified = (gitHubClient.notModifiedCount() - notModifiedBefore).toInt()
            finish(run, result)
            report(result, Duration.ofNanos(System.nanoTime() - startedNanos))
            deleteOldFailures(now)
            // 수집 전 순위가 캐시나 저장분에 남아 있으면 오늘의 리포를 옛 순위로 고를 수 있어서, 고르기 전에 비운다.
            rankingStore.forgetDay(today)
            trendCache.evictAll()
            pickIfReliable(result, now)
            return result
        } catch (e: Exception) {
            run.status = CollectStatus.FAILED
            run.finishedAt = Instant.now()
            run.githubRequests = (gitHubClient.requestCount() - requestsBefore).toInt()
            run.githubNotModified = (gitHubClient.notModifiedCount() - notModifiedBefore).toInt()
            run.error = shorten(e.message ?: e.javaClass.simpleName)
            collectRunRepository.save(run)
            slackNotifier.alert("수집 실패: ${run.error}")
            throw e
        } finally {
            rankingStore.forgetDay(LocalDate.ofInstant(now, ZoneOffset.UTC))
            trendCache.evictAll()
        }
    }

    private class DiscoverResult(val discovered: Int, val error: String?, val captured: Int)

    /**
     * 최근 DISCOVER_DAYS일 안에 만들어진 리포를 찾는다. 검색어 하나는 결과를 1,000개까지만 주므로
     * 기간을 discoverWindowDays일씩 나눠 구간마다 별 많은 순으로 받는다.
     * 검색 결과의 별, 포크, 이슈 수는 그날 스냅샷으로 바로 저장해서, 추적이 이 리포들에 다시 요청하지 않게 한다.
     * 한 페이지라도 실패하면 거기서 멈추고 오류를 돌려준다(그날 오늘의 리포를 보류하는 기준).
     */
    private fun discover(runId: Long, today: LocalDate, now: Instant): DiscoverResult {
        val captured = if (searchSnapshot) snapshotRepository.findRepoIdsCapturedOn(today).toHashSet() else HashSet()
        // 쉬는 리포는 검색에 걸려도 찍지 않는다. 마지막 기록보다 별이 기준 넘게 늘었으면 다시 찍는다.
        val quiet = if (searchSnapshot) {
            inactiveRepoIds(repoRepository.findWatchRows().filter { it.id !in captured }.map { it.id to it.firstSeenAt }, today, now)
        } else {
            emptyMap()
        }
        var quietSkipped = 0
        var discovered = 0
        var snapshots = 0
        var requests = 0
        var incomplete = 0
        for ((from, to) in discoverWindows(today, DISCOVER_DAYS, discoverWindowDays)) {
            val query = "created:$from..$to stars:>$DISCOVER_MIN_STARS"
            for (page in 1..discoverPages) {
                try {
                    if (requests++ > 0 && searchDelayMs > 0) Thread.sleep(searchDelayMs)
                    // 탐색이 한 페이지라도 실패하면 그날 오늘의 리포를 통째로 보류하므로, 일시적인 오류는 한 번 더 해 본다.
                    val response = TransientRetry.once(TRANSIENT_RETRY_DELAY) {
                        gitHubClient.searchRepositories(query, DISCOVER_PER_PAGE, page)
                    }
                    val items = response.items
                    // 스냅샷은 한 쪽을 다 본 뒤 한 번에 저장한다. 하나씩 저장하면 커밋이 리포 수만큼 생긴다.
                    val newSnapshots = ArrayList<RepoSnapshot>(items.size)
                    for (item in items) {
                        val existing = repoRepository.findById(item.id).orElse(null)
                        if (existing == null) {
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
                                ).apply { applyMetadata(item) }
                            )
                            discovered++
                        } else if (searchSnapshot) {
                            // 검색으로 스냅샷을 찍은 리포는 그날 추적(track)을 건너뛴다. 예전에는 여기서 push 시각만 맞춰서,
                            // 만든 지 30일 이내인 리포는 설명, 토픽, 언어, 이름이 처음 본 날 값으로 굳었다(새 리포는 토픽과 설명을
                            // 나중에 다는 일이 많다). 검색 결과에 같은 값이 다 있으니 여기서 맞춘다. 바뀐 게 있을 때만 저장한다.
                            // 검색에 나왔으니 사라진 리포도 아니다.
                            val wasGone = existing.goneAt != null
                            if (existing.applyListing(item) || wasGone) {
                                existing.goneAt = null
                                existing.updatedAt = now
                                repoRepository.save(existing)
                            }
                        }
                        if (searchSnapshot && stillQuiet(quiet[item.id], item.stargazersCount, inactiveRule.minGain)) {
                            quietSkipped++
                            continue
                        }
                        if (searchSnapshot && captured.add(item.id)) {
                            newSnapshots += RepoSnapshot(
                                repoId = item.id,
                                capturedOn = today,
                                stars = item.stargazersCount,
                                forks = item.forksCount,
                                openIssues = item.openIssuesCount,
                                capturedAt = now,
                                // 검색 결과에는 Watch 수(subscribers_count)가 없다.
                                watchers = null,
                                sizeKb = item.size,
                            )
                        }
                    }
                    snapshotRepository.saveAll(newSnapshots)
                    snapshots += newSnapshots.size
                    // 한 페이지가 덜 차면 그 구간은 끝난 것이다. 다만 GitHub가 결과 일부만 돌려준 경우(incomplete_results)는
                    // 덜 찬 게 끝이라는 뜻이 아니어서, 받은 게 있으면 다음 페이지도 물어본다.
                    if (response.incompleteResults) {
                        incomplete++
                        if (items.isEmpty()) break
                    } else if (items.size < DISCOVER_PER_PAGE) {
                        break
                    }
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return DiscoverResult(discovered, "interrupted", snapshots)
                } catch (e: Exception) {
                    log.warn("discover failed on {} page {}", query, page, e)
                    recordFailure(runId, CollectStage.DISCOVER, null, e)
                    return DiscoverResult(discovered, e.message ?: e.javaClass.simpleName, snapshots)
                }
            }
        }
        if (quietSkipped > 0) log.info("discover skipped {} quiet repos", quietSkipped)
        if (incomplete > 0) log.warn("discover got {} incomplete search pages", incomplete)
        return DiscoverResult(discovered, null, snapshots)
    }

    private class TrackResult(
        var tracked: Int = 0,
        var failed: Int = 0,
        var inactive: Int = 0,
        var alreadyCaptured: Int = 0,
        var goneSkipped: Int = 0,
        var goneFound: Int = 0,
        var stoppedByRateLimit: Boolean = false,
    )

    private fun track(runId: Long, today: LocalDate, now: Instant): TrackResult {
        val result = TrackResult()
        // 리포마다 오늘 스냅샷을 따로 조회하지 않고, 이미 찍힌 리포 목록을 한 번에 가져온다.
        val capturedToday = snapshotRepository.findRepoIdsCapturedOn(today).toHashSet()
        // 수집은 십몇 분이 걸린다. 그동안 전체 리포 엔티티(설명, 토픽)를 들고 있지 않게, 고를 때는 번호와 시각만 읽고
        // 엔티티는 차례가 온 묶음만 읽는다.
        val repos = repoRepository.findTrackingRows()
        val inactiveIds = inactiveRepoIds(repos.filter { it.id !in capturedToday }.map { it.id to it.firstSeenAt }, today, now).keys
        result.alreadyCaptured = repos.count { it.id in capturedToday }
        result.inactive = repos.count { it.id !in capturedToday && it.id in inactiveIds }
        // 사라진 리포는 일주일 안에 확인했으면 요청하지 않는다. 매일 404를 받으러 한도를 쓰지 않기 위해서다.
        val goneIds = repos.filter { it.id !in capturedToday && skipGone(it.goneAt, now) }.mapTo(HashSet()) { it.id }
        result.goneSkipped = goneIds.size
        val pending = repos.filter { it.id !in capturedToday && it.id !in inactiveIds && it.id !in goneIds }
        val fetched = ArrayList<Fetched>(SAVE_CHUNK)
        for (repo in inChunks(prioritize(pending.map { it.id }, today), runId, result)) {
            try {
                val item = fetchRepository(repo.id)
                if (item == null) {
                    // 삭제, 비공개 전환, 차단. 실패로 세지 않고 확인한 시각만 남긴다.
                    repo.goneAt = now
                    repoRepository.save(repo)
                    result.goneFound++
                    continue
                }

                repo.goneAt = null

                repo.fullName = item.fullName
                repo.description = item.description
                repo.language = item.language
                repo.htmlUrl = item.htmlUrl
                // 토픽이 바뀐 리포만 다시 쓴다. 목록을 통째로 바꾸면 repo_topics 행을 지우고 다시 넣기 때문이다.
                if (repo.topics != item.topics) repo.topics = item.topics
                repo.fork = item.fork
                repo.archived = item.archived
                repo.pushedAt = item.pushedAt
                repo.applyMetadata(item)
                repo.updatedAt = now

                fetched += Fetched(repo, item)
                if (fetched.size >= SAVE_CHUNK) saveFetched(fetched, today, now, runId, result)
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
        saveFetched(fetched, today, now, runId, result)
        return result
    }

    private data class Fetched(val repo: Repo, val item: GitHubRepo)

    /**
     * 받아 둔 리포를 한 트랜잭션으로 저장하고 비운다. 리포마다 따로 저장하면 커밋과 디스크 기록이 리포 수만큼 생겨서,
     * 수집이 도는 내내 작은 서버의 디스크가 바쁘다. 도중에 앱이 꺼지면 모아 둔 SAVE_CHUNK개까지만 다시 받으면 된다.
     * 묶음에 저장할 수 없는 리포가 하나 섞여 있으면 하나씩 다시 저장해서 그 리포만 실패로 적는다.
     */
    private fun saveFetched(fetched: MutableList<Fetched>, today: LocalDate, now: Instant, runId: Long, result: TrackResult) {
        if (fetched.isEmpty()) return
        try {
            tx.executeWithoutResult { save(fetched, today, now) }
            result.tracked += fetched.size
        } catch (e: Exception) {
            log.warn("saving {} repos together failed, saving one by one: {}", fetched.size, e.message)
            for (one in fetched) {
                try {
                    tx.executeWithoutResult { save(listOf(one), today, now) }
                    result.tracked++
                } catch (single: Exception) {
                    log.warn("track failed for repo {}", one.repo.id, single)
                    recordFailure(runId, CollectStage.TRACK, one.repo.id, single)
                    result.failed++
                }
            }
        }
        fetched.clear()
    }

    // 스냅샷은 저장할 때마다 새로 만든다. 저장하다 실패한 엔티티는 번호가 이미 붙어 있어서 다시 저장할 수 없다.
    private fun save(items: List<Fetched>, today: LocalDate, now: Instant) {
        repoRepository.saveAll(items.map { it.repo })
        snapshotRepository.saveAll(
            items.map { (repo, item) ->
                RepoSnapshot(
                    repoId = repo.id,
                    capturedOn = today,
                    stars = item.stargazersCount,
                    forks = item.forksCount,
                    openIssues = item.openIssuesCount,
                    capturedAt = now,
                    watchers = item.subscribersCount,
                    sizeKb = item.size,
                )
            },
        )
    }

    // 기준일 넘게 지켜본 리포 중 그 기간 별이 기준보다 적게 는 리포(쉬는 리포)와 마지막 스냅샷을 돌려준다.
    // 리포마다 쿼리 2번을 하던 것을, 기간 전과 최신 스냅샷을 묶음으로 한 번씩 읽도록 바꿨다.
    private fun inactiveRepoIds(repos: List<Pair<Long, Instant>>, today: LocalDate, now: Instant): Map<Long, RepoSnapshot> {
        val watchedSince = now.minus(Duration.ofDays(inactiveRule.days))
        val ids = repos.filter { (_, firstSeenAt) -> !firstSeenAt.isAfter(watchedSince) }.map { it.first }
        if (ids.isEmpty()) return emptyMap()
        val before = latestPerRepo(ids, today.minusDays(inactiveRule.days))
        val latest = latestPerRepo(ids, today)
        return ids.filter { id -> isInactive(before[id], latest[id], today, inactiveRule.minGain) }
            .mapNotNull { id -> latest[id]?.let { id to it } }
            .toMap()
    }

    // API 한도로 중간에 멈추면 뒤쪽 리포는 그날 빠진다. 그래서 순위에 영향이 큰 리포(최근 7일 별 증가가 큰 리포)부터,
    // 같으면 마지막으로 찍은 지 오래된 리포부터 가져온다. 세 자리 중 한 자리는 가장 오래 못 찍은 리포에 줘서
    // 늘 뒤에 서는 리포가 생기지 않게 한다. 한도에 안 걸리면 순서만 바뀌고 결과는 같다.
    private fun prioritize(ids: List<Long>, today: LocalDate): List<Long> {
        if (ids.size < 2) return ids
        val targets = priorityTargets(ids, latestPerRepo(ids, today), latestPerRepo(ids, today.minusDays(PRIORITY_DAYS)))
        return CollectPriority.orderWithAging(targets, targets.size)
    }

    /** 순서대로 TRACK_CHUNK개씩만 읽어 하나씩 내준다. 한 묶음을 못 읽으면 실패로 적고 다음 묶음으로 넘어간다. */
    private fun inChunks(ids: List<Long>, runId: Long, result: TrackResult): Sequence<Repo> =
        ids.asSequence().chunked(TRACK_CHUNK).flatMap { chunk ->
            val byId = try {
                repoRepository.findAllById(chunk).associateBy { it.id }
            } catch (e: Exception) {
                log.warn("failed to load {} repos to track", chunk.size, e)
                chunk.forEach { recordFailure(runId, CollectStage.TRACK, it, e) }
                result.failed += chunk.size
                emptyMap()
            }
            chunk.mapNotNull { byId[it] }
        }

    private fun latestPerRepo(ids: List<Long>, day: LocalDate): Map<Long, RepoSnapshot> =
        ids.chunked(ID_CHUNK)
            .flatMap { snapshotRepository.findLatestPerRepoAtOrBefore(it, day) }
            .associateBy { it.repoId }

    private fun fetchRepository(id: Long): GitHubRepo? {
        return try {
            TransientRetry.once(TRANSIENT_RETRY_DELAY) { gitHubClient.getRepository(id) }
        } catch (e: GitHubRateLimitException) {
            if (!rateLimitWaiter.waitUntil(e.resetAt)) throw e
            TransientRetry.once(TRANSIENT_RETRY_DELAY) { gitHubClient.getRepository(id) }
        }
    }

    private fun finish(run: CollectRun, result: CollectResult) {
        val clean = result.failed == 0 && result.discoverError == null && !result.stoppedByRateLimit
        run.status = if (clean) CollectStatus.SUCCEEDED else CollectStatus.PARTIAL
        run.finishedAt = Instant.now()
        run.discovered = result.discovered
        run.tracked = result.tracked
        run.failed = result.failed
        run.alreadyCaptured = result.alreadyCaptured
        run.stoppedByRateLimit = result.stoppedByRateLimit
        run.error = result.discoverError?.let { shorten("discover: $it") }
        collectRunRepository.save(run)
    }

    private fun report(result: CollectResult, elapsed: Duration) {
        val message = reportMessage(result, elapsed)
        if (isClean(result)) slackNotifier.send(message) else slackNotifier.alert(message)
    }

    // 데이터가 많이 빠진 수집으로 오늘의 리포를 고르면 하루 종일 틀린 리포가 걸린다.
    // 보류한 날은 CollectScheduler.retry가 같은 날 다시 수집하고, 기준을 넘으면 그때 고른다.
    private fun pickIfReliable(result: CollectResult, now: Instant) {
        val reason = PickHoldRule.reason(result)
        if (reason == null) {
            // 보류만 알리면 정상으로 골랐는지는 사이트에 들어가야 안다. 고른 날은 무엇을 골랐는지 기록 채널로 남긴다.
            dailyPickService.pickSafely(now)?.let { pick ->
                slackNotifier.send(pickMessage(pick.pickedOn, dailyPickService.namesOn(pick.pickedOn)))
            }
            return
        }
        log.warn("daily pick held: {}", reason)
        slackNotifier.alert("오늘의 리포 보류: $reason, 재수집 때 다시 확인")
    }

    // 실패 기록은 원인을 볼 때만 쓰는데 지우는 곳이 없어 계속 쌓였다. 보관 기간이 지난 것은 수집 끝에 지운다.
    private fun deleteOldFailures(now: Instant) {
        try {
            val deleted = collectFailureRepository.deleteOlderThan(now.minus(Duration.ofDays(FAILURE_KEEP_DAYS)))
            if (deleted > 0) log.info("deleted {} old collect failures", deleted)
        } catch (e: Exception) {
            log.warn("failed to delete old collect failures", e)
        }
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
        private const val PRIORITY_DAYS = 7L
        const val RECHECK_DAYS = 7L

        /**
         * 오늘부터 거슬러 days일을 windowDays일씩 나눈 [시작일, 끝일] 구간. 최근 구간이 먼저 오고, 마지막 구간은 남은 일수만큼 짧다.
         * 예: days 30, windowDays 3이면 (today-2..today), (today-5..today-3), ..., (today-29..today-27)
         */
        fun discoverWindows(today: LocalDate, days: Long, windowDays: Int): List<Pair<LocalDate, LocalDate>> {
            val step = windowDays.coerceAtLeast(1).toLong()
            val earliest = today.minusDays(days - 1)
            val windows = ArrayList<Pair<LocalDate, LocalDate>>()
            var end = today
            while (!end.isBefore(earliest)) {
                val start = maxOf(end.minusDays(step - 1), earliest)
                windows.add(start to end)
                end = start.minusDays(1)
            }
            return windows
        }

        /** 사라졌다고 확인한 지 RECHECK_DAYS가 안 지났으면 건너뛴다. 지나면 한 번 다시 물어서, 다시 공개된 리포를 놓치지 않는다. */
        fun skipGone(goneAt: Instant?, now: Instant): Boolean =
            goneAt != null && goneAt.isAfter(now.minus(Duration.ofDays(RECHECK_DAYS)))

        /**
         * 기간 동안 별이 minGain개보다 적게 늘었으면 건너뛴다. 그런데 건너뛰면 새 스냅샷이 없어서, 기간이 지나면 "최신"과 "기간 전"이
         * 같은 옛 스냅샷이 되어 영원히 건너뛰게 된다(다시 떠도 모른다). 그래서 최신 스냅샷이 RECHECK_DAYS보다 오래됐으면
         * 한 번 다시 가져온다. 비활성 리포 하나당 일주일에 한 번만 요청이 더 든다.
         */
        fun isInactive(old: RepoSnapshot?, current: RepoSnapshot?, today: LocalDate, minGain: Int = 1): Boolean {
            if (old == null || current == null) return false
            if (current.capturedOn.isBefore(today.minusDays(RECHECK_DAYS))) return false
            return current.stars - old.stars < minGain
        }

        /** 쉬는 리포가 검색에 걸렸을 때, 마지막 기록보다 별이 minGain개 넘게 늘지 않았으면 계속 쉰다. */
        fun stillQuiet(last: RepoSnapshot?, starsNow: Int, minGain: Int): Boolean =
            last != null && starsNow - last.stars < minGain

        /** 최근 별 증가량은 가장 최근 스냅샷과 7일 전(없으면 그 전) 스냅샷의 차이를 7일 기준으로 맞춘 값이다. 기록이 모자란 리포는 0으로 본다. */
        fun priorityTargets(
            ids: List<Long>,
            latest: Map<Long, RepoSnapshot>,
            weekAgo: Map<Long, RepoSnapshot>,
        ): List<CollectPriority.Target> = ids.map { id ->
            val current = latest[id]
            val old = weekAgo[id]
            // 정확히 7일 전 기록이 없으면 더 오래된 기록과 비교하게 된다. 12일간 +100이 7일간 +90보다 앞서지 않게
            // 실제 간격으로 나눈 뒤 7일 기준으로 맞춘다.
            val days = if (current != null && old != null) ChronoUnit.DAYS.between(old.capturedOn, current.capturedOn) else 0
            val gain = if (current != null && old != null && days > 0) {
                ((current.stars - old.stars) * PRIORITY_DAYS.toDouble() / days).roundToInt()
            } else {
                0
            }
            CollectPriority.Target(id, gain, current?.capturedOn)
        }

        private const val DISCOVER_DAYS = 30L
        private const val DISCOVER_MIN_STARS = 50
        private const val DISCOVER_PER_PAGE = 100
        private const val ID_CHUNK = 1000
        private const val TRACK_CHUNK = 200
        private const val SAVE_CHUNK = 50
        private val TRANSIENT_RETRY_DELAY = Duration.ofSeconds(3)
        const val FAILURE_KEEP_DAYS = 90L

        // 문제가 없는데도 "()"가 붙던 일부 실패 메시지를 고치고, 걸린 시간을 같이 남긴다.
        fun pickMessage(day: LocalDate, names: List<String>): String =
            "오늘의 리포 선정 ($day): " + names.withIndex().joinToString(", ") { (i, name) -> "${i + 1}) $name" } +
                if (names.size > 1) " (6시간 간격으로 공개)" else ""

        /** 실패, 탐색 오류, 한도 중단이 하나도 없는 수집. 완료 알림은 기록 채널로, 아니면 장애 채널로 보낸다. */
        fun isClean(result: CollectResult): Boolean =
            result.failed == 0 && result.discoverError == null && !result.stoppedByRateLimit

        fun reportMessage(result: CollectResult, elapsed: Duration): String {
            // 같은 날 재수집은 남은 몇 개만 가져와서 추적 수가 작게 나온다. 알림만 보고 수집이 망가졌다고 오해하지 않게 따로 적는다.
            val retry = result.alreadyCaptured > 0
            val captured = if (retry) "이미 수집 ${result.alreadyCaptured}개, " else ""
            val summary = "추적 ${result.tracked}개, ${captured}새로 발견 ${result.discovered}개, 실패 ${result.failed}개, " +
                "소요 ${elapsed.toMinutes()}분 ${elapsed.toSecondsPart()}초"
            val problems = listOfNotNull(
                result.discoverError?.let { "탐색 오류" },
                "API 한도로 중단".takeIf { result.stoppedByRateLimit },
            )
            val kind = if (retry) "재수집" else "수집"
            if (isClean(result)) return "$kind 완료: $summary"
            val detail = if (problems.isEmpty()) "" else problems.joinToString(prefix = " (", postfix = ")")
            return "$kind 일부 실패: $summary$detail"
        }
    }
}
