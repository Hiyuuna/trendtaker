package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.RepoRepository
import org.springframework.cache.annotation.Cacheable
import org.springframework.stereotype.Service

@Service
class OwnerRankService(
    private val trendService: TrendService,
    private val repoRepository: RepoRepository,
) {

    /** 주간 순위를 매길 때 쓰는 리포별 별 수와 증가를 그대로 받아 주인별로 더한다. 새로 수집하는 것은 없다. */
    @Cacheable(TrendCache.OWNERS, sync = true)
    fun weekly(): OwnerRankResponse {
        val week = trendService.weeklyGains()
        if (week.gains.isEmpty()) return OwnerRankResponse(week.from, week.to)
        val repos = repoRepository.findOwnerRows(week.gains.map { it.repoId }).associateBy { it.id }
        val owned = week.gains.mapNotNull { gain ->
            repos[gain.repoId]?.let { OwnedRepo(it.fullName, it.ownerType, gain.stars, gain.gained) }
        }
        return OwnerRankResponse(
            from = week.from,
            to = week.to,
            hot = OwnerRanks.hot(owned),
            rising = OwnerRanks.rising(owned),
            hotPeople = OwnerRanks.hot(owned, peopleOnly = true),
            risingPeople = OwnerRanks.rising(owned, peopleOnly = true),
        )
    }
}
