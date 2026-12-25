package io.github.hiyuuna.trendtaker.ai

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class AiWeeklyItemResponse(
    val rank: Int,
    val fullName: String,
    val htmlUrl: String,
    val starsGained: Int,
    val body: String,
    val bodyEn: String? = null,
    val signals: List<String> = emptyList(),
)

data class AiWeeklyResponse(
    val from: LocalDate?,
    val to: LocalDate?,
    val intro: String? = null,
    val introEn: String? = null,
    val model: String? = null,
    val items: List<AiWeeklyItemResponse> = emptyList(),
)

@RestController
class AiWeeklySummaryController(
    private val weeklyRepository: AiWeeklySummaryRepository,
    private val itemRepository: AiWeeklyItemRepository,
    private val repoRepository: RepoRepository,
    private val snapshotRepository: RepoSnapshotRepository,
) {

    /** 가장 최근 주간 리포트와 그 기간. 없으면 items가 비어 있고, 화면은 아무것도 보여 주지 않는다. */
    @GetMapping("/ai/weekly")
    fun weekly(): AiWeeklyResponse = latest(snapshotRepository.findLatestCapturedOn())

    /**
     * AI가 몇 주째 실패하면 오래된 리포트만 남는다. 지금 순위표와 동떨어진 글을 위에 두면 헷갈리므로,
     * 가장 최근 수집일보다 STALE_DAYS일 넘게 오래된 리포트는 내보내지 않는다.
     */
    fun latest(latestDay: LocalDate?): AiWeeklyResponse {
        val saved = weeklyRepository.findTopByOrderByWeekToDesc() ?: return EMPTY
        if (latestDay != null && ChronoUnit.DAYS.between(saved.weekTo, latestDay) > STALE_DAYS) return EMPTY
        return read(saved) ?: EMPTY
    }

    /** 끝 날짜가 이 기간에 드는 리포트들, 오래된 주부터. 연대기의 한 달 장이 그 달 리포트를 같이 싣는 데 쓴다. */
    fun between(from: LocalDate, to: LocalDate): List<AiWeeklyResponse> =
        weeklyRepository.findAllByWeekToBetweenOrderByWeekTo(from, to).mapNotNull { read(it) }

    private fun read(saved: AiWeeklySummary): AiWeeklyResponse? {
        val rows = itemRepository.findAllByWeeklyIdOrderByWeeklyRank(saved.id!!)
        val repos = repoRepository.findAllById(rows.map { it.repoId }).associateBy { it.id }
        val items = rows.mapNotNull { row ->
            val repo = repos[row.repoId] ?: return@mapNotNull null
            AiWeeklyItemResponse(
                row.weeklyRank, repo.fullName, repo.htmlUrl, row.starsGained, row.body,
                row.bodyEn?.takeIf { it.isNotBlank() }, row.signals.split(',').filter { it.isNotBlank() },
            )
        }
        if (items.isEmpty()) return null
        return AiWeeklyResponse(saved.weekFrom, saved.weekTo, saved.intro, saved.introEn?.takeIf { it.isNotBlank() }, saved.model, items)
    }

    companion object {
        const val STALE_DAYS = 13L
        private val EMPTY = AiWeeklyResponse(null, null)
    }
}
