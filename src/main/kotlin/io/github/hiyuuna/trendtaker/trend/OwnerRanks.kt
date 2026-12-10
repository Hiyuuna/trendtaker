package io.github.hiyuuna.trendtaker.trend

import java.time.LocalDate

data class OwnerRankResponse(
    val from: LocalDate?,
    val to: LocalDate?,
    /** 누적 별이 많은 주인. 조직과 사람을 함께 센다. */
    val hot: List<OwnerRank> = emptyList(),
    /** 이번 주에 별이 많이 늘어난 주인. 조직과 사람을 함께 센다. */
    val rising: List<OwnerRank> = emptyList(),
    /** 조직을 뺀 순위 */
    val hotPeople: List<OwnerRank> = emptyList(),
    val risingPeople: List<OwnerRank> = emptyList(),
)

/**
 * 리포 주인 한 명(또는 한 조직)의 순위.
 * stars와 gained는 수집한 리포만 더한 값이라 GitHub 전체 합과 다르다.
 */
data class OwnerRank(
    val rank: Int,
    val login: String,
    val htmlUrl: String,
    val organization: Boolean,
    val repos: Int,
    val stars: Long,
    val gained: Long,
    /** 순위를 매긴 값(누적 별 또는 증가)에 가장 크게 보탠 리포 */
    val topRepo: String,
)

/** 순위 계산에 쓰는 리포 한 개의 값 */
data class OwnedRepo(
    val fullName: String,
    val ownerType: String?,
    val stars: Int,
    val gained: Int,
)

/**
 * 리포를 주인별로 묶어 순위를 매긴다.
 *
 * 리포 이름은 주인/리포 꼴이라 앞부분이 주인이다. 주인이 조직인지는 수집할 때 받은 ownerType으로 안다.
 * ownerType을 받기 전에 수집한 리포는 값이 없는데, 사람이라고 단정할 수 없어서 조직을 뺀 순위에는 넣지 않는다.
 */
object OwnerRanks {
    const val SHOWN = 5
    private const val ORGANIZATION = "Organization"
    private const val USER = "User"

    fun hot(repos: List<OwnedRepo>, peopleOnly: Boolean = false, limit: Int = SHOWN): List<OwnerRank> =
        rank(repos, peopleOnly, limit, onlyGrowing = false) { it.stars.toLong() }

    /** 별이 줄거나 그대로인 주인은 뜨는 중이 아니라서 뺀다. */
    fun rising(repos: List<OwnedRepo>, peopleOnly: Boolean = false, limit: Int = SHOWN): List<OwnerRank> =
        rank(repos, peopleOnly, limit, onlyGrowing = true) { it.gained.toLong() }

    private fun rank(
        repos: List<OwnedRepo>,
        peopleOnly: Boolean,
        limit: Int,
        onlyGrowing: Boolean,
        value: (OwnedRepo) -> Long,
    ): List<OwnerRank> =
        repos.asSequence()
            .filter { !peopleOnly || it.ownerType == USER }
            .groupBy { it.fullName.substringBefore('/') }
            .map { (login, owned) ->
                Scored(
                    score = owned.sumOf(value),
                    owner = OwnerRank(
                        rank = 0,
                        login = login,
                        htmlUrl = "https://github.com/$login",
                        organization = owned.any { it.ownerType == ORGANIZATION },
                        repos = owned.size,
                        stars = owned.sumOf { it.stars.toLong() },
                        gained = owned.sumOf { it.gained.toLong() },
                        topRepo = owned.maxWith(compareBy<OwnedRepo>(value).thenByDescending { it.fullName }).fullName,
                    ),
                )
            }
            .filter { !onlyGrowing || it.score > 0 }
            .sortedWith(compareByDescending<Scored> { it.score }.thenBy { it.owner.login.lowercase() })
            .take(limit)
            .mapIndexed { index, scored -> scored.owner.copy(rank = index + 1) }

    private class Scored(val score: Long, val owner: OwnerRank)
}
