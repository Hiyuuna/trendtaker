package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class TrendServiceTest {

    @Autowired
    lateinit var trendService: TrendService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-01-02T01:00:00Z")
    private val day1 = "2099-01-01"
    private val day2 = "2099-01-02"
    private val first = 910001L
    private val second = 910002L
    private val third = 910003L

    private fun saveRepo(id: Long) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/hello-$id",
                description = null,
                language = "Kotlin",
                htmlUrl = "https://github.com/octocat/hello-$id",
                topics = emptyList(),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
    }

    private fun saveSnapshot(id: Long, day: String, stars: Int, forks: Int = 0) {
        snapshotRepository.save(
            RepoSnapshot(
                repoId = id,
                capturedOn = LocalDate.parse(day),
                stars = stars,
                forks = forks,
                openIssues = 0,
                capturedAt = now,
            ),
        )
    }

    @Test
    fun reposAreRankedByStarsGained() {
        listOf(first, second, third).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 100)
        saveSnapshot(second, day1, 100)
        saveSnapshot(third, day1, 100)
        saveSnapshot(first, day2, 150)
        saveSnapshot(second, day2, 300)
        saveSnapshot(third, day2, 100)

        val result = trendService.trending(20)

        assertEquals(LocalDate.parse(day1), result.from)
        assertEquals(LocalDate.parse(day2), result.to)
        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$first"), result.items.map { it.fullName })
        assertEquals(listOf(1, 2), result.items.map { it.rank })
        assertEquals(listOf(200, 50), result.items.map { it.gained })
        assertEquals(300, result.items.first().stars)
    }

    @Test
    fun repoWithoutPreviousSnapshotIsExcluded() {
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 100)
        saveSnapshot(first, day2, 130)
        saveSnapshot(second, day2, 5000)

        val result = trendService.trending(20)

        assertEquals(listOf("octocat/hello-$first"), result.items.map { it.fullName })
    }

    @Test
    fun limitCutsTheList() {
        listOf(first, second, third).forEach { saveRepo(it) }
        listOf(first, second, third).forEach { saveSnapshot(it, day1, 100) }
        saveSnapshot(first, day2, 110)
        saveSnapshot(second, day2, 120)
        saveSnapshot(third, day2, 130)

        val result = trendService.trending(2)

        assertEquals(listOf(30, 20), result.items.map { it.gained })
    }

    @Test
    fun latestTwoCollectedDaysAreComparedEvenWithGap() {
        saveRepo(first)
        saveSnapshot(first, day1, 100)
        saveSnapshot(first, "2099-01-05", 180)

        val result = trendService.trending(20)

        assertEquals(LocalDate.parse(day1), result.from)
        assertEquals(LocalDate.parse("2099-01-05"), result.to)
        assertEquals(80, result.items.single().gained)
    }

    @Test
    fun noItemsWhenLatestDayHasNothingToCompare() {
        saveRepo(first)
        saveSnapshot(first, day2, 100)

        val result = trendService.trending(20)

        assertEquals(LocalDate.parse(day2), result.to)
        assertTrue(result.items.isEmpty())
    }

    @Test
    fun dateSelectsThatDayAndItsPreviousCollectedDay() {
        saveRepo(first)
        saveSnapshot(first, day1, 100)
        saveSnapshot(first, day2, 140)
        saveSnapshot(first, "2099-01-03", 400)

        val result = trendService.trending(20, LocalDate.parse(day2))

        assertEquals(LocalDate.parse(day1), result.from)
        assertEquals(LocalDate.parse(day2), result.to)
        assertEquals(40, result.items.single().gained)
    }

    @Test
    fun dateWithoutCollectionUsesLatestDayBeforeIt() {
        saveRepo(first)
        saveSnapshot(first, day1, 100)
        saveSnapshot(first, day2, 120)

        val result = trendService.trending(20, LocalDate.parse("2099-01-04"))

        assertEquals(LocalDate.parse(day2), result.to)
        assertEquals(20, result.items.single().gained)
    }

    @Test
    fun dateBeforeAnyCollectionReturnsEmpty() {
        val result = trendService.trending(20, LocalDate.parse("1999-01-01"))

        assertEquals(null, result.to)
        assertTrue(result.items.isEmpty())
    }

    @Test
    fun weekComparesWithLatestDayAtLeastSevenDaysBefore() {
        saveRepo(first)
        saveSnapshot(first, "2099-01-01", 100)
        saveSnapshot(first, "2099-01-02", 110)
        saveSnapshot(first, "2099-01-08", 160)
        saveSnapshot(first, "2099-01-09", 170)

        val result = trendService.trending(20, period = TrendPeriod.WEEK)

        assertEquals("week", result.period)
        assertEquals(LocalDate.parse("2099-01-02"), result.from)
        assertEquals(LocalDate.parse("2099-01-09"), result.to)
        assertEquals(60, result.items.single().gained)
    }

    @Test
    fun weekUsesEarliestDayWhenHistoryIsShorter() {
        snapshotRepository.deleteAllInBatch()
        saveRepo(first)
        saveSnapshot(first, "2099-01-01", 100)
        saveSnapshot(first, "2099-01-03", 130)

        val result = trendService.trending(20, period = TrendPeriod.WEEK)

        assertEquals(LocalDate.parse("2099-01-01"), result.from)
        assertEquals(30, result.items.single().gained)
    }

    @Test
    fun repoMissingOnBaselineDayUsesItsEarlierSnapshot() {
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, "2099-01-01", 100)
        saveSnapshot(second, "2099-01-01", 50)
        saveSnapshot(first, "2099-01-02", 120)
        saveSnapshot(first, "2099-01-09", 200)
        saveSnapshot(second, "2099-01-09", 90)

        val result = trendService.trending(20, period = TrendPeriod.WEEK)

        assertEquals(LocalDate.parse("2099-01-02"), result.from)
        assertEquals(listOf(80, 40), result.items.map { it.gained })
    }

    @Test
    fun repoFirstSeenAfterBaselineIsExcluded() {
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, "2099-01-01", 100)
        saveSnapshot(second, "2099-01-05", 10)
        saveSnapshot(first, "2099-01-09", 150)
        saveSnapshot(second, "2099-01-09", 500)

        val result = trendService.trending(20, period = TrendPeriod.WEEK)

        assertEquals(listOf("octocat/hello-$first"), result.items.map { it.fullName })
    }

    @Test
    fun previousRankComesFromPreviousPeriod() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 100)
        saveSnapshot(second, day1, 100)
        saveSnapshot(first, day2, 150)
        saveSnapshot(second, day2, 110)
        saveSnapshot(first, "2099-01-03", 170)
        saveSnapshot(second, "2099-01-03", 210)

        val result = trendService.trending(20)

        assertEquals(LocalDate.parse(day1), result.previousFrom)
        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$first"), result.items.map { it.fullName })
        assertEquals(listOf(2, 1), result.items.map { it.previousRank })
    }

    @Test
    fun repoNotRankedInPreviousPeriodHasNoPreviousRank() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 100)
        saveSnapshot(second, day1, 100)
        saveSnapshot(first, day2, 150)
        saveSnapshot(second, day2, 100)
        saveSnapshot(first, "2099-01-03", 160)
        saveSnapshot(second, "2099-01-03", 200)

        val result = trendService.trending(20)

        assertEquals(listOf(null, 1), result.items.map { it.previousRank })
    }

    @Test
    fun noPreviousPeriodWhenHistoryIsShort() {
        snapshotRepository.deleteAllInBatch()
        saveRepo(first)
        saveSnapshot(first, day1, 100)
        saveSnapshot(first, day2, 150)

        val result = trendService.trending(20)

        assertEquals(null, result.previousFrom)
        assertEquals(null, result.items.single().previousRank)
    }

    @Test
    fun rateSortPutsFastGrowingRepoFirst() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second, third).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 10000)
        saveSnapshot(second, day1, 100)
        saveSnapshot(third, day1, 50)
        saveSnapshot(first, day2, 10500)
        saveSnapshot(second, day2, 150)
        saveSnapshot(third, day2, 90)

        val result = trendService.trending(20, sort = TrendSort.RATE)

        assertEquals("rate", result.sort)
        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$first"), result.items.map { it.fullName })
    }

    @Test
    fun forksSortRanksByForksGained() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 100, forks = 10)
        saveSnapshot(second, day1, 100, forks = 10)
        saveSnapshot(first, day2, 300, forks = 12)
        saveSnapshot(second, day2, 120, forks = 40)

        val result = trendService.trending(20, sort = TrendSort.FORKS)

        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$first"), result.items.map { it.fullName })
        assertEquals(listOf(30, 2), result.items.map { it.forksGained })
    }
}
