package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.HistoryPoint
import io.github.hiyuuna.trendtaker.repo.RepoName
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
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
)

@Service
class RepoDetailService(
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
    private val trendService: TrendService,
    private val topicGroupService: TopicGroupService,
) {

    fun detail(fullName: String): RepoDetailResponse? {
        val repo = repoRepository.findFirstByFullNameIgnoreCaseOrderByUpdatedAtDesc(fullName) ?: return null
        val points = snapshotRepository.findByRepoIdOrderByCapturedOnAsc(repo.id)
            .map { HistoryPoint(it.capturedOn, it.stars, it.forks) }
        val ranks = trendService.dailyRanks(repo.id, RANK_DAYS)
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
            day = trendService.standing(repo.id, TrendPeriod.DAY),
            week = trendService.standing(repo.id, TrendPeriod.WEEK),
            month = trendService.standing(repo.id, TrendPeriod.MONTH),
            points = points,
            ranks = ranks,
            bestRank = ranked.minOrNull(),
            rankedDays = ranked.size,
            relatedGroup = group?.name,
            related = related,
        )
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
