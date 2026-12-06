package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import org.springframework.stereotype.Service

@Service
class TopicGroupService(
    private val trendService: TrendService,
    private val repoRepository: RepoRepository,
) {

    fun weekly(): TopicGroupResponse {
        val top = trendService.topRepoIds(TrendService.MAX_LIMIT, TrendPeriod.WEEK)
        val repos = repoRepository.findAllById(top.repoIds).associateBy { it.id }
        val ranked = top.repoIds.mapIndexedNotNull { index, id ->
            repos[id]?.let { RankedRepo(index + 1, it.fullName, it.htmlUrl, it.topics) }
        }
        return TopicGroupResponse(top.from, top.to, TopicGroups.group(ranked))
    }
}
