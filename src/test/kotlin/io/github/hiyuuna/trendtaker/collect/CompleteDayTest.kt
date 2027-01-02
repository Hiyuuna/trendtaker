package io.github.hiyuuna.trendtaker.collect

import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import io.github.hiyuuna.trendtaker.trend.RisingService
import io.github.hiyuuna.trendtaker.trend.StreakService
import io.github.hiyuuna.trendtaker.trend.TrendService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals

/**
 * 수집이 도는 동안에는 오늘 스냅샷이 일부만 들어 있다. 그 반쯤 찬 날로 순위를 내지 않는지 본다.
 */
@SpringBootTest
@Transactional
class CompleteDayTest {

    @Autowired
    lateinit var completeDay: CompleteDay

    @Autowired
    lateinit var trendService: TrendService

    @Autowired
    lateinit var risingService: RisingService

    @Autowired
    lateinit var streakService: StreakService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    @Autowired
    lateinit var collectRunRepository: CollectRunRepository

    private val day1 = LocalDate.parse("2099-05-01")
    private val day2 = LocalDate.parse("2099-05-02")
    private val today = LocalDate.parse("2099-05-03")
    private val todayStart = Instant.parse("2099-05-03T00:05:00Z")
    private val steady = 970001L
    private val young = 970002L

    private fun saveRepo(id: Long) {
        repoRepository.save(
            Repo(
                id = id, fullName = "octocat/complete-$id", description = null, language = "Kotlin",
                htmlUrl = "https://github.com/octocat/complete-$id", topics = emptyList(), fork = false, archived = false,
                createdAt = todayStart, firstSeenAt = todayStart, updatedAt = todayStart,
            ),
        )
    }

    private fun saveStars(id: Long, day: LocalDate, stars: Int) {
        snapshotRepository.save(RepoSnapshot(repoId = id, capturedOn = day, stars = stars, forks = 0, openIssues = 0, capturedAt = todayStart))
    }

    @BeforeEach
    fun setUp() {
        snapshotRepository.deleteAllInBatch()
        collectRunRepository.deleteAllInBatch()
        listOf(steady, young).forEach { saveRepo(it) }
        // 어제까지: steady가 하루 +500으로 1위, young은 +10
        saveStars(steady, day1, 1000)
        saveStars(steady, day2, 1500)
        saveStars(young, day1, 100)
        saveStars(young, day2, 110)
        // 오늘 수집이 막 시작돼 young만 찍혔다(탐색 단계). steady는 아직 차례가 오지 않았다.
        saveStars(young, today, 130)
    }

    @Test
    fun dayOfTheFirstRunningCollectionIsSkipped() {
        collectRunRepository.save(CollectRun(startedAt = todayStart))

        assertEquals(day2, completeDay.latest())
        val result = trendService.trending(20)
        // 반쯤 찬 오늘로 계산하면 young만 있는 순위가 나온다. 어제 순위를 그대로 보여 준다.
        assertEquals(day2, result.to)
        assertEquals(listOf("octocat/complete-$steady", "octocat/complete-$young"), result.items.map { it.fullName })
        assertEquals(day2, risingService.candidates(10).to)
        assertEquals(day2, streakService.streaks().day)
    }

    @Test
    fun askingForTodayByDateDoesNotGetAroundIt() {
        collectRunRepository.save(CollectRun(startedAt = todayStart))

        assertEquals(day2, trendService.trending(20, today).to)
        assertEquals(day1, trendService.trending(20, day1).to)
    }

    @Test
    fun dayIsShownOnceItsCollectionFinished() {
        collectRunRepository.save(CollectRun(startedAt = todayStart, status = CollectStatus.SUCCEEDED, finishedAt = todayStart.plusSeconds(600)))

        assertEquals(today, completeDay.latest())
        assertEquals(today, trendService.trending(20).to)
    }

    @Test
    fun retryOnTheSameDayDoesNotHideTheDayAgain() {
        // 첫 수집이 일부 실패로 끝났고 재수집이 돌고 있다. 이미 보여 주던 오늘이 어제로 돌아가면 안 된다.
        collectRunRepository.save(CollectRun(startedAt = todayStart, status = CollectStatus.PARTIAL, finishedAt = todayStart.plusSeconds(600)))
        collectRunRepository.save(CollectRun(startedAt = todayStart.plusSeconds(3600)))

        assertEquals(today, completeDay.latest())
    }

    @Test
    fun dayWithoutAnyCollectRunIsUsedAsIs() {
        // 수집 기록 없이 스냅샷만 있는 날(직접 넣은 데이터)은 그대로 쓴다.
        assertEquals(today, completeDay.latest())
    }

    @Test
    fun cutOffDayDoesNotHoldBackTheNextDay() {
        // 오늘 수집이 끊긴 채 끝나도, 다음 날 수집이 끝나면 그날이 보인다.
        collectRunRepository.save(CollectRun(startedAt = todayStart, status = CollectStatus.FAILED))
        val tomorrow = today.plusDays(1)
        saveStars(steady, tomorrow, 2500)
        saveStars(young, tomorrow, 140)
        collectRunRepository.save(CollectRun(startedAt = todayStart.plusSeconds(86_400), status = CollectStatus.SUCCEEDED))

        assertEquals(tomorrow, completeDay.latest())
    }

    @Test
    fun dayWhoseCollectionWasCutOffIsSkippedUntilItIsCollectedAgain() {
        // 수집 도중 서버가 꺼져 실패로 닫혔다. young만 찍힌 오늘로 순위를 내면 안 된다.
        collectRunRepository.save(CollectRun(startedAt = todayStart, status = CollectStatus.FAILED, finishedAt = todayStart.plusSeconds(60)))
        assertEquals(day2, completeDay.latest())

        // 재수집이 도는 동안에도 어제를 보여 주고, 끝나면 오늘이 보인다.
        val retry = collectRunRepository.save(CollectRun(startedAt = todayStart.plusSeconds(3600)))
        assertEquals(day2, completeDay.latest())
        retry.status = CollectStatus.SUCCEEDED
        collectRunRepository.save(retry)
        assertEquals(today, completeDay.latest())
    }

    @Test
    fun severalFailedDaysInARowAreAllSkipped() {
        collectRunRepository.save(CollectRun(startedAt = todayStart.minusSeconds(86_400), status = CollectStatus.FAILED))
        collectRunRepository.save(CollectRun(startedAt = todayStart, status = CollectStatus.FAILED))

        assertEquals(day1, completeDay.latest())
    }
}
