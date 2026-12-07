package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

@SpringBootTest
@Transactional
class RepoDetailServiceTest {

    @Autowired
    lateinit var repoDetailService: RepoDetailService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-01-03T01:00:00Z")
    private val first = 930001L
    private val second = 930002L

    private fun save(id: Long, stars: List<Int>) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/detail-$id",
                description = "repo $id",
                language = "Kotlin",
                htmlUrl = "https://github.com/octocat/detail-$id",
                topics = listOf("cli", "kotlin"),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
        listOf("2099-01-01", "2099-01-02", "2099-01-03").zip(stars).forEach { (day, count) ->
            snapshotRepository.save(
                RepoSnapshot(
                    repoId = id,
                    capturedOn = LocalDate.parse(day),
                    stars = count,
                    forks = 0,
                    openIssues = 0,
                    capturedAt = now,
                ),
            )
        }
    }

    @BeforeEach
    fun setUp() {
        snapshotRepository.deleteAllInBatch()
        save(first, listOf(100, 150, 160))
        save(second, listOf(100, 110, 210))
    }

    @Test
    fun detailHasRepoInfoAndHistory() {
        val result = repoDetailService.detail("octocat/detail-$first")!!

        assertEquals("octocat/detail-$first", result.fullName)
        assertEquals("Kotlin", result.language)
        assertEquals(listOf("cli", "kotlin"), result.topics)
        assertEquals(160, result.stars)
        assertEquals(listOf(100, 150, 160), result.points.map { it.stars })
    }

    @Test
    fun standingsUseStarsGained() {
        val result = repoDetailService.detail("octocat/detail-$first")!!

        assertEquals(Standing(2, 10), result.day)
        assertEquals(Standing(2, 60), result.week)
    }

    @Test
    fun dailyRanksCoverEachCollectedDay() {
        val result = repoDetailService.detail("octocat/detail-$first")!!

        assertEquals(
            listOf(DailyRank(LocalDate.parse("2099-01-02"), 1), DailyRank(LocalDate.parse("2099-01-03"), 2)),
            result.ranks,
        )
        assertEquals(1, result.bestRank)
        assertEquals(2, result.rankedDays)
    }

    @Test
    fun unknownRepoReturnsNull() {
        assertNull(repoDetailService.detail("octocat/missing"))
    }
}
