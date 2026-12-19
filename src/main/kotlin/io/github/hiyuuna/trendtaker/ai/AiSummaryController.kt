package io.github.hiyuuna.trendtaker.ai

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.time.LocalDate

data class AiSummaryItem(val fullName: String, val summary: String, val signals: List<String>, val summaryEn: String? = null)

data class AiSummaryResponse(val day: LocalDate?, val model: String?, val items: List<AiSummaryItem>)

@RestController
class AiSummaryController(
    private val summaryRepository: AiSummaryRepository,
    private val repoRepository: RepoRepository,
) {

    /** 가장 최근 날의 AI 요약. 아직 공개되지 않은 오늘의 리포 요약은 공개 시각이 지나야 나온다. */
    @GetMapping("/ai/summaries")
    fun summaries(): AiSummaryResponse = latest(Instant.now())

    fun latest(now: Instant): AiSummaryResponse {
        val day = summaryRepository.findTopByOrderBySummarizedOnDesc()?.summarizedOn
            ?: return AiSummaryResponse(null, null, emptyList())
        val visible = summaryRepository.findAllBySummarizedOn(day)
            .filter { it.visibleFrom?.isAfter(now) != true }
        val names = repoRepository.findAllById(visible.map { it.repoId }).associate { it.id to it.fullName }
        val items = visible.mapNotNull { s ->
            val name = names[s.repoId] ?: return@mapNotNull null
            AiSummaryItem(name, s.summary, s.signals.split(',').filter { it.isNotBlank() }, s.summaryEn?.takeIf { it.isNotBlank() })
        }
        return AiSummaryResponse(day, visible.firstOrNull()?.model, items)
    }
}
