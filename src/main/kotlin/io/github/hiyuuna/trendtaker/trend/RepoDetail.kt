package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.HistoryPoint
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
)

@Service
class RepoDetailService(
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
    private val trendService: TrendService,
) {

    fun detail(fullName: String): RepoDetailResponse? {
        val repo = repoRepository.findFirstByFullNameIgnoreCaseOrderByUpdatedAtDesc(fullName) ?: return null
        val points = snapshotRepository.findByRepoIdOrderByCapturedOnAsc(repo.id)
            .map { HistoryPoint(it.capturedOn, it.stars, it.forks) }
        val ranks = trendService.dailyRanks(repo.id, RANK_DAYS)
        val ranked = ranks.mapNotNull { it.rank }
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
        )
    }

    companion object {
        const val RANK_DAYS = 30
    }
}

@RestController
class RepoDetailController(private val repoDetailService: RepoDetailService) {

    @GetMapping("/repos/{owner}/{name}")
    fun detail(@PathVariable owner: String, @PathVariable name: String): RepoDetailResponse =
        repoDetailService.detail("$owner/$name")
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "repository not tracked")
}
