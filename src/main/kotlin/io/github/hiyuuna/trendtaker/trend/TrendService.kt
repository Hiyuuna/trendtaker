package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.collect.CompleteDay
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.cache.annotation.Cacheable
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.locks.ReentrantLock

/** 순위 후보를 거를 때 쓰는 리포 정보. */
class RepoFilter(val language: String?, val createdAt: Instant, val pushedAt: Instant?)

@Service
class TrendService(
    private val snapshotRepository: RepoSnapshotRepository,
    private val repoRepository: RepoRepository,
    rankingStrategies: List<RankingStrategy>,
    private val trendCache: TrendCache,
    private val rankingStore: RankingStore,
    private val completeDay: CompleteDay,
) {
    private val strategies = rankingStrategies.associateBy { it.sort }

    // 캐시에 없는 순위는 한 번에 하나만 계산한다. 계산마다 리포 수천 개를 읽어 들여서,
    // 지난 날짜 여러 개를 동시에 물으면 같은 양이 요청 수만큼 메모리에 겹쳐 올라간다.
    // 온 순서대로 차례를 준다. 리포 상세 하나가 30일 치를 이어서 물어도 다른 요청이 사이에 들어간다.
    private val computing = ReentrantLock(true)

    // 지금 계산 중이거나 줄을 선 순위. 같은 순위를 묻는 요청은 줄을 따로 서지 않고 이 결과를 함께 받는다.
    private val inFlight = ConcurrentHashMap<RankingKey, CompletableFuture<Ranking>>()

    init {
        val missing = TrendSort.entries - strategies.keys
        check(missing.isEmpty()) { "no ranking strategy for $missing" }
    }

    @Cacheable(TrendCache.TRENDING)
    fun trending(
        limit: Int,
        date: LocalDate? = null,
        period: TrendPeriod = TrendPeriod.DAY,
        sort: TrendSort = TrendSort.GAINED,
        language: String? = null,
        newOnly: Boolean = false,
    ): TrendResponse {
        val label = period.name.lowercase()
        val sortLabel = sort.name.lowercase()
        val to = latestDayUpTo(date)
            ?: return TrendResponse(label, null, null, emptyList(), sort = sortLabel, language = language)
        val from = baselineDay(to, period)
            ?: return TrendResponse(label, null, to, emptyList(), sort = sortLabel, language = language)

        // 아무 리포도 쓰지 않는 언어는 결과가 비어 있을 수밖에 없다. 계산하게 두면 없는 이름을 바꿔 가며 묻는 것만으로
        // 캐시를 계속 비껴가며 무거운 계산을 시킬 수 있다.
        if (language != null && !isKnownLanguage(language)) {
            return TrendResponse(label, from, to, emptyList(), sort = sortLabel, language = language)
        }

        val current = ranking(to, from, sort, language, newOnly)
        val gains = current.top(limit.coerceIn(1, MAX_LIMIT))
        val previousFrom = baselineDay(from, period)
        val previousRanks = previousFrom
            ?.let { ranking(from, it, sort, language, newOnly).all() }
            ?.mapIndexed { index, gain -> gain.repoId to index + 1 }
            ?.toMap()
            ?: emptyMap()

        val repos = repoRepository.findAllById(gains.map { it.repoId }).associateBy { it.id }
        val tracked = trackedDays(gains.map { it.repoId }, to, from)
        val items = gains.mapIndexed { index, gain ->
            val repo = repos.getValue(gain.repoId)
            TrendItem(
                index + 1, repo.fullName, repo.htmlUrl, gain.stars, gain.gained,
                previousRanks[gain.repoId], gain.forksGained, gain.issuesGained, gain.watchersGained,
                // 엔티티의 토픽 목록은 리포 엔티티를 통째로 붙들고 있어서, 캐시에는 값만 복사해 담는다.
                repo.language, repo.topics.toList(), repo.description, tracked[gain.repoId],
            )
        }
        return TrendResponse(label, from, to, items, previousFrom, sortLabel, current.watcherWeight, language)
    }

    private fun isKnownLanguage(language: String): Boolean =
        language.lowercase() in trendCache.languageNames { repoRepository.findLanguages().mapTo(HashSet()) { it.lowercase() } }

    /**
     * 구간 안에서 처음 수집한 리포가 며칠 치 증가인지(리포 ID -> 일수). 화면이 "4일 치"처럼 같이 보여 주게 한다.
     * 화면에 나가는 상위 리포만 확인한다. 비교일까지 기록이 있는 리포는 구간 전체를 본 것이라 넣지 않는다.
     */
    private fun trackedDays(repoIds: List<Long>, to: LocalDate, from: LocalDate): Map<Long, Int> {
        if (repoIds.isEmpty()) return emptyMap()
        val full = snapshotRepository.findLatestPerRepoAtOrBefore(repoIds, from).mapTo(HashSet()) { it.repoId }
        val late = repoIds.filter { it !in full }
        if (late.isEmpty()) return emptyMap()
        return snapshotRepository.findEarliestPerRepoBetween(late, from, to)
            .associate { it.repoId to ChronoUnit.DAYS.between(it.capturedOn, to).toInt() }
    }

    fun topRepoIds(limit: Int, period: TrendPeriod): TopRepos {
        val to = latestDayUpTo(null) ?: return TopRepos(null, null, emptyList())
        val from = baselineDay(to, period) ?: return TopRepos(null, to, emptyList())
        return TopRepos(from, to, ranking(to, from, TrendSort.GAINED).top(limit).map { it.repoId })
    }

    fun topRepoIdsBefore(limit: Int, period: TrendPeriod, to: LocalDate): TopRepos {
        val from = baselineDay(to, period) ?: return TopRepos(null, to, emptyList())
        return TopRepos(from, to, ranking(to, from, TrendSort.GAINED).top(limit).map { it.repoId })
    }

    /** 이번 주 순위 후보 전체의 별 수와 증가. 주인별 순위처럼 리포를 다시 묶어 세는 곳에서 쓴다. */
    fun weeklyGains(): WeeklyGains {
        val to = latestDayUpTo(null) ?: return WeeklyGains(null, null, emptyList())
        val from = baselineDay(to, TrendPeriod.WEEK) ?: return WeeklyGains(null, to, emptyList())
        return WeeklyGains(from, to, ranking(to, from, TrendSort.GAINED).all())
    }

    fun standing(repoId: Long, period: TrendPeriod): Standing {
        val (to, from) = periodDays(period) ?: return Standing(null, null)
        return standingAt(repoId, to, from)
    }

    fun dailyRanks(repoId: Long, days: Int): List<DailyRank> =
        recentDayPairs(days).map { (to, from) -> DailyRank(to, topRanks(to, from)[repoId]) }

    /** 기간(일, 주, 월) 순위를 계산할 기준일과 비교일. 데이터가 모자라면 null. */
    fun periodDays(period: TrendPeriod): Pair<LocalDate, LocalDate>? {
        val to = latestDayUpTo(null) ?: return null
        val from = baselineDay(to, period) ?: return null
        return to to from
    }

    /** 최근 days개의 (기준일, 전날) 쌍을 오래된 날부터 돌려준다. 상세 화면의 30일 일간 순위에 쓴다. */
    fun recentDayPairs(days: Int): List<Pair<LocalDate, LocalDate>> {
        val pairs = mutableListOf<Pair<LocalDate, LocalDate>>()
        var to = completeDay.latest() ?: return pairs
        repeat(days) {
            val from = snapshotRepository.findLatestCapturedOnBefore(to) ?: return pairs.reversed()
            pairs += to to from
            to = from
        }
        return pairs.reversed()
    }

    /**
     * 한 구간(from → to)의 별 증가 순위를 리포 ID → (순위, 증가량) 표로 만든다.
     * 이 표는 어느 리포 상세를 열든 같다. 그래서 리포마다 순위 전체를 다시 계산하지 않도록 구간별로 캐시하고,
     * 수집이 끝나면 TrendCache.evictAll()이 다른 캐시와 함께 비운다.
     * 같은 클래스 안에서 부르면 캐시를 거치지 않으니, 캐시를 쓰려면 다른 빈(RepoDetailService)에서 부른다.
     */
    @Cacheable(TrendCache.RANK_TABLE, key = "#to.toString() + '/' + #from.toString()")
    fun rankTable(to: LocalDate, from: LocalDate): Map<Long, Standing> {
        val table = HashMap<Long, Standing>()
        ranking(to, from, TrendSort.GAINED).all().forEachIndexed { index, gain ->
            table.putIfAbsent(gain.repoId, Standing(if (index < MAX_LIMIT) index + 1 else null, gain.gained))
        }
        return table
    }

    /**
     * 한 구간의 상위 MAX_LIMIT개 순위(리포 ID -> 순위). 리포 상세의 30일 일간 순위가 쓴다.
     * 순위만 있으면 되는데 rankTable을 쓰면 리포 수천 개짜리 표 30개가 캐시에 남는다.
     */
    @Cacheable(TrendCache.TOP_RANKS, key = "#to.toString() + '/' + #from.toString()")
    fun topRanks(to: LocalDate, from: LocalDate): Map<Long, Int> =
        ranking(to, from, TrendSort.GAINED, keep = false).top(MAX_LIMIT).withIndex().associate { (index, gain) -> gain.repoId to index + 1 }

    private fun standingAt(repoId: Long, to: LocalDate, from: LocalDate): Standing =
        rankTable(to, from)[repoId] ?: Standing(null, null)

    @Cacheable(TrendCache.LANGUAGES, sync = true)
    fun languages(limit: Int): List<LanguageCount> {
        val to = completeDay.latest() ?: return emptyList()
        val repoIds = snapshotRepository.findRepoIdsCapturedOn(to)
        // 언어 개수만 세므로 리포 엔티티(토픽, 설명) 대신 필요한 칸만 읽는다.
        return repoRepository.findFilterRows(repoIds)
            .mapNotNull { it.language }
            .groupingBy { it }
            .eachCount()
            .map { (language, count) -> LanguageCount(language, count) }
            .sortedWith(compareByDescending<LanguageCount> { it.count }.thenBy { it.language })
            .take(limit)
    }

    /**
     * 순위 계산 결과를 구간, 정렬, 필터별로 캐시한다. 일간 순위 한 번에 오늘 순위와 비교용 이전 순위를 계산하고,
     * 리포 상세(rankTable), 주인별 순위(weeklyGains)도 같은 계산을 다시 했다. 이제 한 번 계산하면 함께 쓴다.
     * 같은 키를 동시에 요청하면 한 요청만 계산하고 나머지는 결과를 기다린다. 다른 키끼리도 계산은 한 번에 하나씩 한다.
     */
    private fun ranking(
        to: LocalDate,
        from: LocalDate,
        sort: TrendSort,
        language: String? = null,
        newOnly: Boolean = false,
        keep: Boolean = true,
    ): Ranking {
        val cache = trendCache.ranking() ?: return computeRanking(to, from, sort, language, newOnly)
        val key = RankingKey(to, from, sort, language?.lowercase(), newOnly)
        cache.get(key, Ranking::class.java)?.let { return it }
        // 기다리는 동안 다른 요청이 같은 순위를 채웠을 수 있어서, 차례가 오면 캐시를 다시 본다.
        // 잠금을 캐시 안쪽에 두면 503이 캐시 예외로 감싸여 500으로 나간다.
        return shared(key) {
            if (keep) cache.get(key) { computeRanking(to, from, sort, language, newOnly) }!!
            // 30일 치를 이어서 물을 때마다 담으면, 몇 칸 없는 캐시에서 지금 쓰는 일간, 주간, 월간 순위가 밀려난다.
            else cache.get(key, Ranking::class.java) ?: computeRanking(to, from, sort, language, newOnly)
        }
    }

    /**
     * 같은 순위를 동시에 물으면 먼저 온 요청 하나만 줄을 서고 나머지는 그 결과를 기다린다. 따로 줄을 서면
     * 같은 질문끼리 줄을 다 채워서 다른 화면의 요청이 503으로 밀려난다.
     * 실패도 함께 받는다. Caffeine의 잠금(sync)에 맡기면 실패한 뒤 기다리던 요청이 한 명씩 차례로 다시 시도해서,
     * 뒤쪽 요청은 1분 넘게 묶인다.
     */
    private fun shared(key: RankingKey, compute: () -> Ranking): Ranking {
        val mine = CompletableFuture<Ranking>()
        val earlier = inFlight.putIfAbsent(key, mine)
        if (earlier != null) {
            return try {
                earlier.get(SHARE_WAIT_SECONDS, TimeUnit.SECONDS)
            } catch (e: ExecutionException) {
                throw e.cause ?: e
            } catch (e: TimeoutException) {
                throw busy()
            }
        }
        return try {
            oneAtATime(compute).also { mine.complete(it) }
        } catch (e: Throwable) {
            mine.completeExceptionally(e)
            throw e
        } finally {
            inFlight.remove(key, mine)
        }
    }

    private fun busy() =
        ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "too many rankings are being computed, try again shortly")

    /**
     * 차례가 오래 오지 않으면 503으로 돌려보낸다. 끝없이 기다리면 요청 스레드가 다 묶여 다른 화면까지 멈춘다.
     * 같은 이유로 이미 줄이 길면 기다리지 않고 바로 돌려보낸다. 기다리는 요청도 스레드를 하나씩 잡고 있다.
     */
    private fun oneAtATime(compute: () -> Ranking): Ranking {
        if (computing.queueLength >= MAX_WAITING || !computing.tryLock(COMPUTE_WAIT_SECONDS, TimeUnit.SECONDS)) {
            throw busy()
        }
        return try {
            compute()
        } finally {
            computing.unlock()
        }
    }

    private data class RankingKey(
        val to: LocalDate,
        val from: LocalDate,
        val sort: TrendSort,
        val language: String?,
        val newOnly: Boolean,
    )

    private fun computeRanking(
        to: LocalDate,
        from: LocalDate,
        sort: TrendSort,
        language: String?,
        newOnly: Boolean,
    ): Ranking {
        val candidates = candidates(to, from)
        if (candidates.isEmpty()) return Ranking(emptyList(), compareBy<Gain> { it.repoId })
        val gains = eligible(candidates, to, language, newOnly)
        // 비교일 별 수는 지금 별에서 증가를 빼면 된다. 관심도 정렬만 이 값을 쓴다.
        val context = RankingContext(from, to, candidates.associate { it.repoId to it.stars - it.gained })
        return strategies.getValue(sort).rank(gains, context)
    }

    /** 구간의 후보는 저장해 둔 것을 먼저 읽고, 없으면 스냅샷으로 계산해 저장한다. */
    private fun candidates(to: LocalDate, from: LocalDate): List<Gain> =
        rankingStore.load(to, from) ?: computeCandidates(to, from).also { rankingStore.save(to, from, it) }

    private fun computeCandidates(to: LocalDate, from: LocalDate): List<Gain> {
        val latest = snapshotRepository.findByCapturedOn(to)
        if (latest.isEmpty()) return emptyList()
        // 비교일에 찍힌 스냅샷은 날짜 하나로 바로 읽고, 그날 빠진 리포만 리포별 최신값을 찾는다.
        val before = HashMap<Long, RepoSnapshot>()
        snapshotRepository.findByCapturedOn(from).associateByTo(before) { it.repoId }
        val missing = latest.map { it.repoId }.filter { it !in before }
        if (missing.isNotEmpty()) {
            snapshotRepository.findLatestPerRepoAtOrBefore(missing, from).associateByTo(before) { it.repoId }
        }
        // 비교일까지 기록이 없는 리포는 구간 안에서 처음 수집한 리포다. 예전에는 순위에서 통째로 뺐는데,
        // 그러면 처음 본 지 7일이 안 된 리포는 주간에, 30일이 안 된 리포는 월간에 못 들어가서
        // 막 뜨기 시작한 새 리포가 주간, 월간 순위에 보이지 않았다. 처음 수집한 날의 값과 비교해 넣는다.
        // 처음 수집하기 전에 늘어난 별은 모르므로 이 증가는 실제보다 작거나 같다(부풀리지 않는다).
        // 일간은 비교일이 바로 앞 수집일이라 그 사이에 낀 날이 없어서, 오늘 처음 본 리포는 그대로 빠진다.
        val unseen = latest.map { it.repoId }.filter { it !in before }
        val firstSeen = HashMap<Long, RepoSnapshot>()
        unseen.chunked(ID_CHUNK).forEach { ids ->
            snapshotRepository.findEarliestPerRepoBetween(ids, from, to).associateByTo(firstSeen) { it.repoId }
        }
        // 비교 스냅샷이 비교일보다 오래된 리포(그날 안 찍힌 리포)는 구간보다 긴 기간의 증가를 갖고 있다.
        // 그대로 쓰면 며칠 치가 하루치로 보이므로 구간 길이에 맞춘다(GainScale).
        val span = ChronoUnit.DAYS.between(from, to)
        return latest.mapNotNull { now ->
            (before[now.repoId] ?: firstSeen[now.repoId])?.let { then ->
                val actual = ChronoUnit.DAYS.between(then.capturedOn, to)
                Gain(
                    now.repoId, now.stars,
                    GainScale.toSpan(now.stars - then.stars, actual, span),
                    GainScale.toSpan(now.forks - then.forks, actual, span),
                    GainScale.toSpan(now.openIssues - then.openIssues, actual, span),
                    now.watchers,
                    watchersGained(now.watchers, then.watchers)?.let { GainScale.toSpan(it, actual, span) },
                )
            }
        }
    }

    /** 수집이 끝난 뒤 일간(오늘, 이전 순위 비교용 어제), 주간, 월간 후보를 미리 계산해 저장한다. */
    fun precompute() {
        val to = latestDayUpTo(null) ?: return
        for (period in TrendPeriod.entries) {
            val from = baselineDay(to, period) ?: continue
            candidates(to, from)
            baselineDay(from, period)?.let { candidates(from, it) }
        }
        rankingStore.prune(to.minusDays(STORE_KEEP_DAYS))
    }

    private fun watchersGained(now: Int?, then: Int?): Int? =
        if (now == null || then == null) null else now - then

    private fun eligible(gains: List<Gain>, to: LocalDate, language: String?, newOnly: Boolean): List<Gain> {
        if (gains.isEmpty()) return gains
        val cutoff = to.minusDays(PUSH_WINDOW_DAYS).atStartOfDay().toInstant(ZoneOffset.UTC)
        // 신생 리포: 기준일로부터 NEW_REPO_DAYS 안에 만들어진 리포만 남긴다.
        val createdCutoff = to.minusDays(NEW_REPO_DAYS).atStartOfDay().toInstant(ZoneOffset.UTC)
        val repos = trendCache.repoFilters {
            repoRepository.findAllFilterRows().associate { it.id to RepoFilter(it.language, it.createdAt, it.pushedAt) }
        }
        return gains.filter { gain ->
            val repo = repos[gain.repoId]
            val pushed = repo?.pushedAt?.let { it >= cutoff } ?: true
            val matches = language == null || repo?.language.equals(language, ignoreCase = true)
            val isNew = !newOnly || (repo != null && repo.createdAt >= createdCutoff)
            pushed && matches && isNew
        }
    }

    /**
     * 가장 최근 수집일에 찍힌 리포마다 별 수와 하루 증가. 리포 분석(/insights)이 리포마다 부르는데 값은 어느 리포나 같아서
     * 수집 한 번에 한 번만 읽는다. 별 수만 쓰므로 스냅샷 엔티티로 읽지 않는다.
     */
    @Cacheable(TrendCache.DAY_STATS, sync = true)
    fun latestStats(): Map<Long, RepoStat> {
        val to = completeDay.latest() ?: return emptyMap()
        val starsBefore = snapshotRepository.findLatestCapturedOnBefore(to)
            ?.let { day -> snapshotRepository.findStarsCapturedOn(day).associate { it.repoId to it.stars } }
            ?: emptyMap()
        return snapshotRepository.findStarsCapturedOn(to).associate { now ->
            now.repoId to RepoStat(now.stars, starsBefore[now.repoId]?.let { now.stars - it } ?: 0)
        }
    }

    /**
     * 리포마다 마지막으로 찍힌 별 수. latestStats는 가장 최근 수집일에 찍힌 리포만 담아서,
     * 그날 건너뛴 리포(쉬는 리포, 실패한 리포)의 별 수는 여기서 따로 읽는다.
     * 서버 메모리가 빠듯해서 스냅샷을 통째로 읽지 않고 리포 번호와 별 수만 읽고, 1000개씩 나눠 묻는다.
     * 검색 색인을 다시 만들 때(수집 뒤, 시작할 때) 한 번만 부른다. 화면 요청마다 부르지 않는다.
     */
    fun lastKnownStars(repoIds: Collection<Long>): Map<Long, Int> {
        val stars = HashMap<Long, Int>(repoIds.size * 2)
        repoIds.chunked(ID_CHUNK).forEach { ids ->
            snapshotRepository.findLastStars(ids).forEach { row ->
                stars[(row[0] as Number).toLong()] = (row[1] as Number).toInt()
            }
        }
        return stars
    }

    private fun latestDayUpTo(date: LocalDate?): LocalDate? =
        // 수집이 도는 날은 반쯤 찬 데이터라 순위를 내지 않는다(CompleteDay).
        if (date == null) completeDay.latest() else completeDay.latestUpTo(date)

    private fun baselineDay(to: LocalDate, period: TrendPeriod): LocalDate? {
        if (period == TrendPeriod.DAY) return snapshotRepository.findLatestCapturedOnBefore(to)
        return snapshotRepository.findLatestCapturedOnAtOrBefore(to.minusDays(period.days))
            ?: snapshotRepository.findEarliestCapturedOn()?.takeIf { it < to }
    }

    data class TopRepos(val from: LocalDate?, val to: LocalDate?, val repoIds: List<Long>)

    data class WeeklyGains(val from: LocalDate?, val to: LocalDate?, val gains: List<Gain>)

    companion object {
        private const val COMPUTE_WAIT_SECONDS = 10L
        // 줄에서 기다리는 시간에 계산하는 시간을 더한 값.
        private const val SHARE_WAIT_SECONDS = 20L
        // 요청 스레드(server.tomcat.threads.max)의 3분의 1보다 적게 둬서, 줄이 꽉 차도 다른 화면은 뜨게 한다.
        const val MAX_WAITING = 15
        const val MAX_LIMIT = 100
        const val PUSH_WINDOW_DAYS = 90L
        // 리포 상세의 30일 일간 순위까지 저장분으로 읽도록 그보다 조금 넉넉히 둔다.
        private const val STORE_KEEP_DAYS = 40L
        const val NEW_REPO_DAYS = 30L
        private const val ID_CHUNK = 1000
    }
}
