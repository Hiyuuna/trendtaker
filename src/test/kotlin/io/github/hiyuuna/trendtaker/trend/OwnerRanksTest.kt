package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OwnerRanksTest {

    private fun repo(fullName: String, type: String?, stars: Int, gained: Int) = OwnedRepo(fullName, type, stars, gained)

    private val repos = listOf(
        repo("bigcorp/app", "Organization", 50000, 100),
        repo("bigcorp/sdk", "Organization", 30000, 50),
        repo("octocat/hello", "User", 20000, 900),
        repo("octocat/tiny", "User", 500, 10),
        repo("newbie/hit", "User", 3000, 2500),
        repo("old/unknown", null, 40000, 0),
    )

    @Test
    fun hotAddsUpStarsPerOwner() {
        val hot = OwnerRanks.hot(repos)

        assertEquals(listOf("bigcorp", "old", "octocat", "newbie"), hot.map { it.login })
        assertEquals(listOf(1, 2, 3, 4), hot.map { it.rank })
        val first = hot.first()
        assertEquals(80000, first.stars)
        assertEquals(150, first.gained)
        assertEquals(2, first.repos)
        assertEquals("bigcorp/app", first.topRepo)
        assertEquals("https://github.com/bigcorp", first.htmlUrl)
        assertTrue(first.organization)
    }

    @Test
    fun risingAddsUpGainsAndLeavesOutOwnersThatDidNotGrow() {
        val rising = OwnerRanks.rising(repos)

        assertEquals(listOf("newbie", "octocat", "bigcorp"), rising.map { it.login })
        assertEquals(910, rising[1].gained)
        // 가장 크게 보탠 리포는 순위를 매긴 값(증가)으로 고른다.
        assertEquals("octocat/hello", rising[1].topRepo)
    }

    @Test
    fun peopleOnlyLeavesOutOrganizationsAndOwnersOfUnknownType() {
        val hot = OwnerRanks.hot(repos, peopleOnly = true)

        assertEquals(listOf("octocat", "newbie"), hot.map { it.login })
        assertEquals(listOf(1, 2), hot.map { it.rank })
        assertFalse(hot.any { it.organization })
    }

    @Test
    fun ownersWithSameScoreAreOrderedByNameAndLimited() {
        val same = listOf("delta", "Alpha", "charlie", "bravo").map { repo("$it/repo", "User", 100, 10) }

        val hot = OwnerRanks.hot(same, limit = 3)

        assertEquals(listOf("Alpha", "bravo", "charlie"), hot.map { it.login })
    }

    @Test
    fun emptyInputGivesEmptyRanks() {
        assertTrue(OwnerRanks.hot(emptyList()).isEmpty())
        assertTrue(OwnerRanks.rising(emptyList()).isEmpty())
    }
}
