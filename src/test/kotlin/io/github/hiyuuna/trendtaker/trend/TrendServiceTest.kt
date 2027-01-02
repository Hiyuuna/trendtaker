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
import kotlin.test.assertNull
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

    private fun saveRepo(
        id: Long,
        pushedAt: Instant? = null,
        language: String? = "Kotlin",
        createdAt: Instant = now,
        description: String? = null,
    ) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/hello-$id",
                description = description,
                language = language,
                htmlUrl = "https://github.com/octocat/hello-$id",
                topics = emptyList(),
                fork = false,
                archived = false,
                createdAt = createdAt,
                pushedAt = pushedAt,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
    }

    private fun saveSnapshot(
        id: Long,
        day: String,
        stars: Int,
        forks: Int = 0,
        issues: Int = 0,
        watchers: Int? = null,
    ) {
        snapshotRepository.save(
            RepoSnapshot(
                repoId = id,
                capturedOn = LocalDate.parse(day),
                stars = stars,
                forks = forks,
                openIssues = issues,
                capturedAt = now,
                watchers = watchers,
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
    fun rankTableHoldsEveryRepoStandingForTheSameDays() {
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 100)
        saveSnapshot(second, day1, 100)
        saveSnapshot(first, day2, 150)
        saveSnapshot(second, day2, 300)

        val table = trendService.rankTable(LocalDate.parse(day2), LocalDate.parse(day1))

        assertEquals(Standing(1, 200), table[second])
        assertEquals(Standing(2, 50), table[first])
        assertNull(table[999999L])
        // 상세 화면이 쓰던 계산과 같은 값이어야 한다.
        assertEquals(trendService.standing(first, TrendPeriod.DAY), table[first])
        assertEquals(listOf(DailyRank(LocalDate.parse(day2), 2)), trendService.dailyRanks(first, 30))
    }

    @Test
    fun itemCarriesRepositoryDescription() {
        saveRepo(first, description = "Query log files with SQL")
        saveRepo(second)
        saveSnapshot(first, day1, 100)
        saveSnapshot(second, day1, 100)
        saveSnapshot(first, day2, 300)
        saveSnapshot(second, day2, 150)

        val items = trendService.trending(20).items

        assertEquals("Query log files with SQL", items.first { it.fullName == "octocat/hello-$first" }.description)
        assertNull(items.first { it.fullName == "octocat/hello-$second" }.description)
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
        // second는 비교일(01-02)에 없어서 01-01 기록과 비교한다. 8일 동안 +40이라 7일 기준으로 맞추면 35다.
        assertEquals(listOf(80, 35), result.items.map { it.gained })
    }

    @Test
    fun dailyGainOfRepoSkippedForDaysIsAveraged() {
        // 쉬는 리포는 며칠에 한 번만 찍힌다. 다시 찍힌 날 그 사이 증가가 하루치로 순위에 들어가면 안 된다.
        listOf(first, second, third).forEach { saveRepo(it) }
        saveSnapshot(first, "2099-01-01", 100)
        saveSnapshot(first, "2099-01-08", 900)
        saveSnapshot(first, "2099-01-09", 1000)
        // second: 8일 만에 다시 찍혔고 그 사이 +400. 하루 평균은 50이다.
        saveSnapshot(second, "2099-01-01", 100)
        saveSnapshot(second, "2099-01-09", 500)
        // third: 8일 동안 +3. 하루 평균이 1개가 안 돼서 일간 순위에 들지 않는다.
        saveSnapshot(third, "2099-01-01", 10)
        saveSnapshot(third, "2099-01-09", 13)

        val result = trendService.trending(20)

        assertEquals(LocalDate.parse("2099-01-08"), result.from)
        assertEquals(listOf("octocat/hello-$first", "octocat/hello-$second"), result.items.map { it.fullName })
        assertEquals(listOf(100, 50), result.items.map { it.gained })
    }

    @Test
    fun repoFirstSeenInsideThePeriodIsRankedByGainSinceThen() {
        // 예전에는 비교일에 기록이 없는 리포를 뺐다. 그러면 처음 본 지 7일이 안 된 새 리포가 주간 순위에 못 들어간다.
        // 처음 수집한 날(01-05)의 값과 비교해 넣고, 며칠 치인지 같이 돌려준다.
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, "2099-01-01", 100)
        saveSnapshot(second, "2099-01-05", 10)
        saveSnapshot(first, "2099-01-09", 150)
        saveSnapshot(second, "2099-01-09", 500)

        val result = trendService.trending(20, period = TrendPeriod.WEEK)

        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$first"), result.items.map { it.fullName })
        assertEquals(listOf(490, 50), result.items.map { it.gained })
        assertEquals(listOf(4, null), result.items.map { it.trackedDays })
    }

    @Test
    fun repoFirstSeenOnTheLatestDayHasNothingToCompare() {
        // 오늘 처음 수집한 리포는 비교할 값이 하나도 없어서 어느 기간 순위에도 들지 않는다.
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, "2099-01-01", 100)
        saveSnapshot(first, "2099-01-09", 150)
        saveSnapshot(second, "2099-01-09", 500)

        val result = trendService.trending(20, period = TrendPeriod.WEEK)

        assertEquals(listOf("octocat/hello-$first"), result.items.map { it.fullName })
    }

    @Test
    fun newRepoFilterWorksOnMonthlyRanking() {
        // 월간은 30일 전 기록이 있는 리포만 남았고 새 리포 필터는 만든 지 30일 이내만 남겨서, 둘을 같이 켜면 늘 비었다.
        snapshotRepository.deleteAllInBatch()
        saveRepo(first, createdAt = Instant.parse("2098-06-01T00:00:00Z"))
        saveRepo(second, createdAt = Instant.parse("2099-02-01T00:00:00Z"))
        saveSnapshot(first, "2099-01-10", 1000)
        saveSnapshot(first, "2099-02-09", 1400)
        saveSnapshot(second, "2099-02-03", 60)
        saveSnapshot(second, "2099-02-09", 900)

        val result = trendService.trending(20, period = TrendPeriod.MONTH, newOnly = true)

        assertEquals(listOf("octocat/hello-$second"), result.items.map { it.fullName })
        assertEquals(840, result.items.single().gained)
        assertEquals(6, result.items.single().trackedDays)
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

    @Test
    fun issuesSortRanksByIssuesGained() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 100, issues = 5)
        saveSnapshot(second, day1, 100, issues = 5)
        saveSnapshot(first, day2, 300, issues = 6)
        saveSnapshot(second, day2, 110, issues = 25)

        val result = trendService.trending(20, sort = TrendSort.ISSUES)

        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$first"), result.items.map { it.fullName })
        assertEquals(listOf(20, 1), result.items.map { it.issuesGained })
    }

    @Test
    fun interestSortWeightsWatchersByStarToWatcherRatio() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 1000, watchers = 10)
        saveSnapshot(second, day1, 1000, watchers = 10)
        saveSnapshot(first, day2, 1100, watchers = 10)
        saveSnapshot(second, day2, 1080, watchers = 13)

        val result = trendService.trending(20, sort = TrendSort.INTEREST)

        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$first"), result.items.map { it.fullName })
        assertEquals(listOf(3, 0), result.items.map { it.watchersGained })
        assertEquals(2180.0 / 23, result.watcherWeight!!, 0.0001)
    }

    @Test
    fun watcherBonusIsCappedAtStarsGained() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 1000, watchers = 10)
        saveSnapshot(second, day1, 50, watchers = 1)
        saveSnapshot(first, day2, 1150, watchers = 10)
        saveSnapshot(second, day2, 53, watchers = 3)

        val result = trendService.trending(20, sort = TrendSort.INTEREST)

        assertEquals(listOf("octocat/hello-$first", "octocat/hello-$second"), result.items.map { it.fullName })
    }

    @Test
    fun interestSortFallsBackToStarsWithoutWatcherHistory() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second).forEach { saveRepo(it) }
        saveSnapshot(first, day1, 100)
        saveSnapshot(second, day1, 100)
        saveSnapshot(first, day2, 150, watchers = 5)
        saveSnapshot(second, day2, 300, watchers = 1)

        val result = trendService.trending(20, sort = TrendSort.INTEREST)

        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$first"), result.items.map { it.fullName })
        assertEquals(listOf(null, null), result.items.map { it.watchersGained })
    }

    @Test
    fun otherSortsHaveNoWatcherWeight() {
        snapshotRepository.deleteAllInBatch()
        saveRepo(first)
        saveSnapshot(first, day1, 100, watchers = 1)
        saveSnapshot(first, day2, 150, watchers = 2)

        val result = trendService.trending(20)

        assertEquals(null, result.watcherWeight)
        assertEquals(listOf(1), result.items.map { it.watchersGained })
    }

    @Test
    fun languageFilterKeepsOnlyThatLanguageIgnoringCase() {
        snapshotRepository.deleteAllInBatch()
        saveRepo(first, language = "Kotlin")
        saveRepo(second, language = "Python")
        saveRepo(third, language = null)
        listOf(first, second, third).forEach { saveSnapshot(it, day1, 100) }
        saveSnapshot(first, day2, 150)
        saveSnapshot(second, day2, 300)
        saveSnapshot(third, day2, 400)

        val result = trendService.trending(20, language = "python")

        assertEquals(listOf("octocat/hello-$second"), result.items.map { it.fullName })
        assertEquals("python", result.language)
    }

    @Test
    fun languageNoRepoUsesIsEmptyButKeepsThePeriod() {
        snapshotRepository.deleteAllInBatch()
        saveRepo(first, language = "Kotlin")
        saveSnapshot(first, day1, 100)
        saveSnapshot(first, day2, 150)

        val result = trendService.trending(20, language = "no-such-language")

        assertEquals(emptyList(), result.items)
        assertEquals("no-such-language", result.language)
        assertEquals(trendService.trending(20).to, result.to)
    }

    @Test
    fun previousRankIsCountedWithinTheSameLanguage() {
        snapshotRepository.deleteAllInBatch()
        saveRepo(first, language = "Kotlin")
        saveRepo(second, language = "Python")
        listOf(first, second).forEach { saveSnapshot(it, "2099-01-01", 100) }
        saveSnapshot(first, "2099-01-02", 200)
        saveSnapshot(second, "2099-01-02", 300)
        saveSnapshot(first, "2099-01-03", 250)
        saveSnapshot(second, "2099-01-03", 310)

        val result = trendService.trending(20, LocalDate.parse("2099-01-03"), language = "Kotlin")

        assertEquals(listOf(1), result.items.map { it.previousRank })
    }

    @Test
    fun newOnlyKeepsReposCreatedWithin30Days() {
        snapshotRepository.deleteAllInBatch()
        saveRepo(first)
        saveRepo(second, createdAt = Instant.parse("2098-10-01T00:00:00Z"))
        listOf(first, second).forEach { saveSnapshot(it, day1, 100) }
        saveSnapshot(first, day2, 150)
        saveSnapshot(second, day2, 300)

        val result = trendService.trending(20, newOnly = true)

        assertEquals(listOf("octocat/hello-$first"), result.items.map { it.fullName })
    }

    @Test
    fun previousRankIsCountedAmongNewReposOnly() {
        snapshotRepository.deleteAllInBatch()
        saveRepo(first)
        saveRepo(second)
        saveRepo(third, createdAt = Instant.parse("2098-10-01T00:00:00Z"))
        listOf(first, second, third).forEach { saveSnapshot(it, "2099-01-01", 100) }
        saveSnapshot(first, "2099-01-02", 200)
        saveSnapshot(second, "2099-01-02", 150)
        saveSnapshot(third, "2099-01-02", 500)
        saveSnapshot(first, "2099-01-03", 250)
        saveSnapshot(second, "2099-01-03", 300)
        saveSnapshot(third, "2099-01-03", 510)

        val result = trendService.trending(20, LocalDate.parse("2099-01-03"), newOnly = true)

        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$first"), result.items.map { it.fullName })
        assertEquals(listOf(2, 1), result.items.map { it.previousRank })
    }

    @Test
    fun languagesAreCountedOnLatestDay() {
        snapshotRepository.deleteAllInBatch()
        saveRepo(first, language = "Kotlin")
        saveRepo(second, language = "Python")
        saveRepo(third, language = "Python")
        listOf(first, second, third).forEach { saveSnapshot(it, day2, 100) }

        val result = trendService.languages(10)

        assertEquals(listOf(LanguageCount("Python", 2), LanguageCount("Kotlin", 1)), result)
    }

    @Test
    fun repoNotPushedFor90DaysIsExcluded() {
        snapshotRepository.deleteAllInBatch()
        saveRepo(first, pushedAt = Instant.parse("2098-09-01T00:00:00Z"))
        saveRepo(second, pushedAt = Instant.parse("2098-12-20T00:00:00Z"))
        saveRepo(third)
        listOf(first, second, third).forEach { saveSnapshot(it, day1, 100) }
        saveSnapshot(first, day2, 500)
        saveSnapshot(second, day2, 200)
        saveSnapshot(third, day2, 150)

        val result = trendService.trending(20)

        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$third"), result.items.map { it.fullName })
    }

    @Test
    fun hotSortWeightsRecentDaysMore() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second).forEach { saveRepo(it) }
        listOf(first, second).forEach { saveSnapshot(it, "2099-01-01", 100) }
        saveSnapshot(first, "2099-01-02", 160)
        saveSnapshot(second, "2099-01-02", 100)
        saveSnapshot(first, "2099-01-08", 160)
        saveSnapshot(second, "2099-01-08", 140)

        val gained = trendService.trending(20, period = TrendPeriod.WEEK)
        val hot = trendService.trending(20, period = TrendPeriod.WEEK, sort = TrendSort.HOT)

        assertEquals(listOf("octocat/hello-$first", "octocat/hello-$second"), gained.items.map { it.fullName })
        assertEquals("hot", hot.sort)
        assertEquals(listOf("octocat/hello-$second", "octocat/hello-$first"), hot.items.map { it.fullName })
        assertEquals(listOf(40, 60), hot.items.map { it.gained })
    }

    @Test
    fun hotSortHandlesMissingDays() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second).forEach { saveRepo(it) }
        listOf(first, second).forEach { saveSnapshot(it, "2099-01-01", 100) }
        saveSnapshot(second, "2099-01-02", 200)
        saveSnapshot(first, "2099-01-08", 170)
        saveSnapshot(second, "2099-01-08", 200)

        val result = trendService.trending(20, period = TrendPeriod.WEEK, sort = TrendSort.HOT)

        assertEquals(listOf("octocat/hello-$first", "octocat/hello-$second"), result.items.map { it.fullName })
    }

    @Test
    fun hotSortOnDayKeepsGainedOrder() {
        snapshotRepository.deleteAllInBatch()
        listOf(first, second, third).forEach { saveRepo(it) }
        listOf(first, second, third).forEach { saveSnapshot(it, day1, 100) }
        saveSnapshot(first, day2, 120)
        saveSnapshot(second, day2, 180)
        saveSnapshot(third, day2, 150)

        val gained = trendService.trending(20)
        val hot = trendService.trending(20, sort = TrendSort.HOT)

        assertEquals(gained.items.map { it.fullName }, hot.items.map { it.fullName })
    }
}
