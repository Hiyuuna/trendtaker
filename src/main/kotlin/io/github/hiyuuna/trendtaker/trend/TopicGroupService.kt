package io.github.hiyuuna.trendtaker.trend

import org.springframework.cache.annotation.Cacheable
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import org.springframework.stereotype.Service

@Service
class TopicGroupService(
    private val trendService: TrendService,
    private val repoRepository: RepoRepository,
) {

    @Cacheable(TrendCache.TOPICS, sync = true)
    fun weekly(): TopicGroupResponse {
        val top = trendService.topRepoIds(TrendService.MAX_LIMIT, TrendPeriod.WEEK)
        val repos = repoRepository.findAllById(top.repoIds).associateBy { it.id }
        val ranked = top.repoIds.mapIndexedNotNull { index, id ->
            repos[id]?.let { RankedRepo(index + 1, it.fullName, it.htmlUrl, it.topics) }
        }
        val previous = top.from?.let { trendService.topRepoIdsBefore(TrendService.MAX_LIMIT, TrendPeriod.WEEK, it) }
            ?.takeIf { it.from != null }
        val previousTopics = previous?.let { p -> repoRepository.findAllById(p.repoIds).map { it.topics } }
        // 그룹 이름은 같은 뜻 토픽을 합친 이름이라, 리포 수도 같은 이름으로 모아서 센다.
        val names = TopicGroups.mergedNames(ranked.map { it.topics }, previousTopics.orEmpty())
        val currentCounts = topicCounts(ranked.map { it.topics }, names)
        val previousCounts = previousTopics?.let { topicCounts(it, names) }
        // 그룹 이름도 같은 표로 만든다. 따로 만들면 두 표기의 이번 주 리포 수가 같을 때 대표 이름이 서로 달라져서,
        // 그룹 이름으로 센 리포 수가 0으로 나왔다.
        val groups = TopicGroups.group(ranked, names = names).map { group ->
            group.copy(
                topicRepos = currentCounts[group.name] ?: 0,
                previousTopicRepos = previousCounts?.let { it[group.name] ?: 0 },
            )
        }
        val keywords = TopicGroups.keywords(ranked.map { it.topics }, previousTopics)
        return TopicGroupResponse(top.from, top.to, groups, previous?.from, previous?.to, keywords)
    }

    private fun topicCounts(topicLists: List<List<String>>, names: Map<String, String>): Map<String, Int> =
        topicLists.flatMap { topics -> topics.map { TopicGroups.nameOf(it, names) }.distinct() }
            .groupingBy { it }
            .eachCount()
}
