package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.springframework.stereotype.Component
import java.time.temporal.ChronoUnit

@Component
class GainedRanking : RankingStrategy {
    override val sort = TrendSort.GAINED

    override fun rank(gains: List<Gain>, context: RankingContext) = Ranking(
        gains.filter { it.gained > 0 },
        compareByDescending<Gain> { it.gained }.thenByDescending { it.stars }.thenBy { it.repoId },
    )
}

@Component
class RateRanking : RankingStrategy {
    override val sort = TrendSort.RATE

    override fun rank(gains: List<Gain>, context: RankingContext) = Ranking(
        gains.filter { it.gained > 0 && it.stars - it.gained >= MIN_RATE_BASE },
        compareByDescending<Gain> { it.rate }.thenByDescending { it.gained }.thenBy { it.repoId },
    )

    companion object {
        const val MIN_RATE_BASE = 100
    }
}

@Component
class ForksRanking : RankingStrategy {
    override val sort = TrendSort.FORKS

    override fun rank(gains: List<Gain>, context: RankingContext) = Ranking(
        gains.filter { it.forksGained > 0 },
        compareByDescending<Gain> { it.forksGained }.thenByDescending { it.gained }.thenBy { it.repoId },
    )
}

@Component
class IssuesRanking : RankingStrategy {
    override val sort = TrendSort.ISSUES

    override fun rank(gains: List<Gain>, context: RankingContext) = Ranking(
        gains.filter { it.issuesGained > 0 },
        compareByDescending<Gain> { it.issuesGained }.thenByDescending { it.gained }.thenBy { it.repoId },
    )
}

@Component
class InterestRanking : RankingStrategy {
    override val sort = TrendSort.INTEREST

    override fun rank(gains: List<Gain>, context: RankingContext): Ranking {
        val weight = watcherWeight(gains)
        val scores = gains.associate { it.repoId to it.gained + watcherBonus(it, weight) }
        return Ranking(
            gains.filter { scores.getValue(it.repoId) > 0 },
            compareByDescending<Gain> { scores.getValue(it.repoId) }
                .thenByDescending { it.gained }
                .thenBy { it.repoId },
            weight,
        )
    }

    private fun watcherBonus(gain: Gain, weight: Double): Double {
        val watchers = (gain.watchersGained ?: 0).coerceAtLeast(0)
        return minOf(weight * watchers, gain.gained.coerceAtLeast(0).toDouble())
    }

    private fun watcherWeight(gains: List<Gain>): Double {
        val withWatchers = gains.filter { (it.watchers ?: 0) > 0 }
        val watchers = withWatchers.sumOf { it.watchers!!.toLong() }
        if (watchers == 0L) return 0.0
        return withWatchers.sumOf { it.stars.toLong() }.toDouble() / watchers
    }
}

@Component
class HotRanking(
    private val snapshotRepository: RepoSnapshotRepository,
) : RankingStrategy {
    override val sort = TrendSort.HOT

    override fun rank(gains: List<Gain>, context: RankingContext): Ranking {
        val positive = gains.filter { it.gained > 0 }
        val scores = hotScores(positive.map { it.repoId }, context)
        return Ranking(
            positive,
            compareByDescending<Gain> { scores.getValue(it.repoId) }
                .thenByDescending { it.gained }
                .thenBy { it.repoId },
        )
    }

    private fun hotScores(repoIds: List<Long>, context: RankingContext): Map<Long, Double> {
        if (repoIds.isEmpty()) return emptyMap()
        val (from, to, baseStars) = context
        val span = ChronoUnit.DAYS.between(from, to).toDouble()
        val scores = HashMap<Long, Double>(repoIds.size * 2)
        // 월간은 리포 수천 개의 30일 치라 20만 줄 가까이 된다. 한꺼번에 올리지 않고 리포를 나눠 읽어 점수만 남긴다.
        for (ids in repoIds.chunked(READ_CHUNK)) {
            val byRepo = snapshotRepository.findStarPoints(ids, from.plusDays(1), to).groupBy { it.repoId }
            ids.associateWithTo(scores) { id ->
                var previous = baseStars.getValue(id)
                byRepo[id].orEmpty().sortedBy { it.capturedOn }.sumOf { snapshot ->
                    val gained = snapshot.stars - previous
                    previous = snapshot.stars
                    val day = ChronoUnit.DAYS.between(from, snapshot.capturedOn)
                    gained * (MIN_WEIGHT + (MAX_WEIGHT - MIN_WEIGHT) * day / span)
                }
            }
        }
        return scores
    }

    companion object {
        const val MIN_WEIGHT = 2.0
        const val MAX_WEIGHT = 5.0
        private const val READ_CHUNK = 500
    }
}
