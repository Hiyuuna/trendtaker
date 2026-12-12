package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.history.EstimatedPoint
import io.github.hiyuuna.trendtaker.history.StarHistoryStore
import io.github.hiyuuna.trendtaker.history.StarSampling
import io.github.hiyuuna.trendtaker.repo.HistoryPoint
import io.github.hiyuuna.trendtaker.repo.RepoName
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.cache.annotation.Cacheable
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.time.LocalDate

data class Standing(val rank: Int?, val gained: Int?)

data class DailyRank(val date: LocalDate, val rank: Int?)

data class RepoDetailResponse(
    val fullName: String,
    val htmlUrl: String,
    val description: String?,
    val language: String?,
    val topics: List<String>,
    val stars: Int?,
    val day: Standing,
    val week: Standing,
    val month: Standing,
    val points: List<HistoryPoint>,
    val ranks: List<DailyRank>,
    val bestRank: Int?,
    val rankedDays: Int,
    val relatedGroup: String? = null,
    val related: List<TopicGroupRepo> = emptyList(),
    // 직접 수집하기 전의 별 추이. GitHub에서 별 누른 시각으로 추정한 값이라 points와 따로 준다.
    val estimated: List<EstimatedPoint> = emptyList(),
    // 만든 곳 칸에 쓰는 값. 수집할 때 이미 받는 응답에 들어 있어서 따로 부르지 않는다. 예전 리포는 비어 있을 수 있다.
    val ownerType: String? = null,
    val createdAt: Instant? = null,
    val license: String? = null,
)

@Service
class RepoDetailService(
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
    private val trendService: TrendService,
    private val topicGroupService: TopicGroupService,
    private val starHistoryStore: StarHistoryStore,
) {

    // 기간별 순위와 30일 일간 순위를 매번 새로 계산해서 요청 하나가 무겁다. 수집 뒤에만 바뀌니 캐시하고,
    // 없는 리포 이름으로 캐시가 채워지지 않게 null은 담지 않는다. 수집이 끝나면 TrendCache가 비운다.
    @Cacheable(TrendCache.REPO_DETAIL, key = "#p0.toLowerCase()", unless = "#result == null")
    fun detail(fullName: String): RepoDetailResponse? {
        val repo = repoRepository.findFirstByFullNameIgnoreCaseOrderByUpdatedAtDesc(fullName) ?: return null
        val points = snapshotRepository.findByRepoIdOrderByCapturedOnAsc(repo.id)
            .map { HistoryPoint(it.capturedOn, it.stars, it.forks) }
        // 순위 표는 리포와 상관없이 구간마다 같아서 캐시된 표를 꺼내 이 리포 줄만 읽는다.
        val ranks = trendService.recentDayPairs(RANK_DAYS)
            .map { (to, from) -> DailyRank(to, trendService.rankTable(to, from)[repo.id]?.rank) }
        val ranked = ranks.mapNotNull { it.rank }
        // 이번 주 토픽 그룹(캐시됨)에서 이 리포가 속한 그룹을 찾아 나머지 리포를 보여 준다.
        val group = topicGroupService.weekly().groups.firstOrNull { g ->
            g.repos.any { it.fullName.equals(repo.fullName, ignoreCase = true) }
        }
        val related = group?.repos
            ?.filterNot { it.fullName.equals(repo.fullName, ignoreCase = true) }
            ?.take(RELATED_LIMIT)
            .orEmpty()
        return RepoDetailResponse(
            fullName = repo.fullName,
            htmlUrl = repo.htmlUrl,
            description = repo.description,
            language = repo.language,
            topics = repo.topics,
            stars = points.lastOrNull()?.stars,
            day = standing(repo.id, TrendPeriod.DAY),
            week = standing(repo.id, TrendPeriod.WEEK),
            month = standing(repo.id, TrendPeriod.MONTH),
            points = points,
            ranks = ranks,
            bestRank = ranked.minOrNull(),
            rankedDays = ranked.size,
            relatedGroup = group?.name,
            related = related,
            estimated = StarSampling.beforeObserved(starHistoryStore.points(repo.id), points.firstOrNull()?.date),
            ownerType = repo.ownerType,
            createdAt = repo.createdAt,
            license = repo.license,
        )
    }

    private fun standing(repoId: Long, period: TrendPeriod): Standing {
        val (to, from) = trendService.periodDays(period) ?: return Standing(null, null)
        return trendService.rankTable(to, from)[repoId] ?: Standing(null, null)
    }

    companion object {
        const val RANK_DAYS = 30
        const val RELATED_LIMIT = 5
    }
}

@RestController
class RepoDetailController(private val repoDetailService: RepoDetailService) {

    @GetMapping("/repos/{owner}/{name}")
    fun detail(@PathVariable owner: String, @PathVariable name: String): RepoDetailResponse {
        if (!RepoName.isPlausible(owner, name)) throw ResponseStatusException(HttpStatus.NOT_FOUND, "repository not tracked")
        return repoDetailService.detail("$owner/$name")
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "repository not tracked")
    }
}
