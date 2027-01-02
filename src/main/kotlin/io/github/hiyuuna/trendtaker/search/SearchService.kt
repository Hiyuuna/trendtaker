package io.github.hiyuuna.trendtaker.search

import io.github.hiyuuna.trendtaker.algo.Text
import io.github.hiyuuna.trendtaker.algo.Trie
import io.github.hiyuuna.trendtaker.collect.CollectFinishedEvent
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.trend.TrendService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Service

@Service
class SearchService(
    private val repoRepository: RepoRepository,
    private val trendService: TrendService,
    private val searchIndex: SearchIndex,
    @Value("\${search.trend-weight:1.0}") private val trendWeight: Float,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    // 자동완성(트라이)과 오타 교정용 단어 목록. 색인을 다시 만들 때 같이 바꾼다.
    @Volatile
    private var suggestions = Trie()

    @Volatile
    private var dictionary: Set<String> = emptySet()

    // 예약 수집과 수동 수집 모두 끝나면 색인을 다시 만든다. 예전에는 예약 수집 쪽에서만 불렀다.
    // 색인이 없는 동안 검색은 빈 결과를 준다. 그래서 캐시 채우기(CacheWarmer, 10)보다 먼저 만든다.
    @EventListener(ApplicationReadyEvent::class, CollectFinishedEvent::class)
    @Order(5)
    fun refresh() {
        try {
            val stats = trendService.latestStats()
            // GitHub에서 사라진 리포는 검색에 내보내지 않는다. 눌러도 없는 페이지로 간다.
            val ids = repoRepository.findSearchableIds()
            // 가장 최근 수집일에 찍히지 않은 리포(쉬는 리포, 그날 실패한 리포)는 stats에 없다.
            // 별 수를 0으로 두면 검색 결과에 별 0개로 보이고 자동완성에서도 맨 뒤로 밀려서, 마지막으로 찍힌 별 수를 쓴다.
            // 오늘 증가는 오늘 찍힌 리포만 알 수 있으므로 그대로 0이다.
            val lastStars = trendService.lastKnownStars(ids.filter { it !in stats })
            // 전체 리포 엔티티를 한꺼번에 올리지 않게 나눠 읽고, 색인에 넣을 값만 남긴다.
            val docs = ids.chunked(READ_CHUNK).flatMap { chunk ->
                repoRepository.findAllById(chunk).map { repo ->
                    val stat = stats[repo.id]
                    SearchDoc(
                        id = repo.id,
                        fullName = repo.fullName,
                        htmlUrl = repo.htmlUrl,
                        description = repo.description,
                        language = repo.language,
                        topics = repo.topics.toList(),
                        stars = stat?.stars ?: lastStars[repo.id] ?: 0,
                        gained = stat?.gained ?: 0,
                    )
                }
            }
            searchIndex.rebuild(docs)
            suggestions = Trie().apply {
                docs.forEach { doc ->
                    insert(doc.fullName, doc.stars.toLong())
                    insert(doc.fullName, doc.stars.toLong(), key = doc.fullName.substringAfter('/'))
                }
            }
            dictionary = docs.flatMap { doc -> doc.topics + Text.tokens(doc.fullName.substringAfter('/').replace('-', ' ')) }.toSet()
            log.info("search index rebuilt: {} repos", docs.size)
        } catch (e: Exception) {
            log.warn("search index rebuild failed", e)
        }
    }

    fun search(query: String, limit: Int, language: String?, trend: Boolean = true): SearchResponse {
        val weight = if (trend) trendWeight else 0f
        val items = searchIndex.search(query, limit.coerceIn(1, MAX_LIMIT), language, weight)
        val didYouMean = if (items.isEmpty()) Text.closeMatches(query, dictionary, DID_YOU_MEAN) else emptyList()
        return SearchResponse(query, items, trend, didYouMean)
    }

    /** 리포 이름 앞부분으로 자동완성 후보를 별 많은 순서로 돌려준다. owner/name과 name 둘 다로 찾을 수 있다. */
    fun suggest(prefix: String, limit: Int): List<String> =
        suggestions.complete(prefix.trim(), limit.coerceIn(1, MAX_SUGGESTIONS))

    companion object {
        const val MAX_LIMIT = 100
        const val MAX_SUGGESTIONS = 10
        private const val DID_YOU_MEAN = 3
        private const val READ_CHUNK = 500
    }
}
