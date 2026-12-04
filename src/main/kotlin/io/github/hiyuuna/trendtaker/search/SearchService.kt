package io.github.hiyuuna.trendtaker.search

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.trend.TrendService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service

@Service
class SearchService(
    private val repoRepository: RepoRepository,
    private val trendService: TrendService,
    private val searchIndex: SearchIndex,
    @Value("\${search.trend-weight:1.0}") private val trendWeight: Float,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(ApplicationReadyEvent::class)
    fun refresh() {
        try {
            val stats = trendService.latestStats()
            val docs = repoRepository.findAll().filter { !it.archived }.map { repo ->
                val stat = stats[repo.id]
                SearchDoc(
                    id = repo.id,
                    fullName = repo.fullName,
                    htmlUrl = repo.htmlUrl,
                    description = repo.description,
                    language = repo.language,
                    topics = repo.topics,
                    stars = stat?.stars ?: 0,
                    gained = stat?.gained ?: 0,
                )
            }
            searchIndex.rebuild(docs)
            log.info("search index rebuilt: {} repos", docs.size)
        } catch (e: Exception) {
            log.warn("search index rebuild failed", e)
        }
    }

    fun search(query: String, limit: Int, language: String?, trend: Boolean = true): SearchResponse {
        val weight = if (trend) trendWeight else 0f
        val items = searchIndex.search(query, limit.coerceIn(1, MAX_LIMIT), language, weight)
        return SearchResponse(query, items, trend)
    }

    companion object {
        const val MAX_LIMIT = 100
    }
}
