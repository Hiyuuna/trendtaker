package io.github.hiyuuna.trendtaker.trend

import org.springframework.cache.annotation.Cacheable
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import org.springframework.stereotype.Service

@Service
class TopicGroupService(
    private val trendService: TrendService,
    private val repoRepository: RepoRepository,
) {

    @Cacheable(TrendCache.TOPICS)
    fun weekly(): TopicGroupResponse {
        val top = trendService.topRepoIds(TrendService.MAX_LIMIT, TrendPeriod.WEEK)
        val repos = repoRepository.findAllById(top.repoIds).associateBy { it.id }
        val ranked = top.repoIds.mapIndexedNotNull { index, id ->
            repos[id]?.let { RankedRepo(index + 1, it.fullName, it.htmlUrl, it.topics) }
        }
        val previous = top.from?.let { trendService.topRepoIdsBefore(TrendService.MAX_LIMIT, TrendPeriod.WEEK, it) }
            ?.takeIf { it.from != null }
        val previousTopics = previous?.let { p -> repoRepository.findAllById(p.repoIds).map { it.topics } }
        val currentCounts = topicCounts(ranked.map { it.topics })
        val previousCounts = previousTopics?.let { topicCounts(it) }
        val groups = TopicGroups.group(ranked).map { group ->
            group.copy(
                topicRepos = currentCounts[group.name] ?: 0,
                previousTopicRepos = previousCounts?.let { it[group.name] ?: 0 },
            )
        }
        val keywords = TopicGroups.keywords(ranked.map { it.topics }, previousTopics)
        return TopicGroupResponse(top.from, top.to, groups, previous?.from, previous?.to, keywords)
    }

    private fun topicCounts(topicLists: List<List<String>>): Map<String, Int> =
        topicLists.flatMap { topics -> topics.map { it.lowercase() }.distinct() }
            .groupingBy { it }
            .eachCount()
}
