package io.github.hiyuuna.trendtaker.pick

import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.RepoExtras
import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.mockito.BDDMockito.given
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@SpringBootTest
@Transactional
class DailyPickServiceTest {

    @Autowired
    lateinit var dailyPickService: DailyPickService

    @Autowired
    lateinit var pickRepository: DailyPickRepository

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    @MockitoBean
    lateinit var translator: CloudflareTranslator

    @MockitoBean
    lateinit var gitHubClient: GitHubClient

    private val now = Instant.parse("2099-01-09T01:00:00Z")
    private val base = "2099-01-01"
    private val before = "2099-01-08"
    private val today = "2099-01-09"

    @BeforeEach
    fun clear() {
        pickRepository.deleteAllInBatch()
        snapshotRepository.deleteAllInBatch()
    }

    private fun saveStars(id: Long, vararg stars: Pair<String, Int>) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/pick-$id",
                description = "repo $id",
                language = "Kotlin",
                htmlUrl = "https://github.com/octocat/pick-$id",
                topics = listOf("cli"),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
        stars.forEach { (day, count) ->
            snapshotRepository.save(
                RepoSnapshot(
                    repoId = id, capturedOn = LocalDate.parse(day), stars = count,
                    forks = 0, openIssues = 0, capturedAt = now,
                ),
            )
        }
    }

    private fun saveRisingAndSteady() {
        // 평소 하루 10개 → 최근 하루 100개: 급상승
        saveStars(930001, base to 100, before to 170, today to 270)
        // 평소에도 하루 100개: 급상승은 아니지만 일간 증가량은 큼
        saveStars(930002, base to 1000, before to 1700, today to 1800)
    }

    @Test
    fun picksRisingRepoFirst() {
        saveRisingAndSteady()

        val pick = assertNotNull(dailyPickService.pickLatest(now))

        assertEquals(930001L, pick.repoId)
        assertEquals(PickSource.RISING, pick.source)
        assertEquals(1, pick.sourceRank)
        assertEquals(LocalDate.parse(today), pick.pickedOn)
        assertEquals(100, pick.gained)
        assertEquals(170, pick.gained7d)
        assertEquals(10.0, pick.ratio)
    }

    @Test
    fun skipsAlreadyPickedRepoAndFallsBackToDaily() {
        saveRisingAndSteady()
        pickRepository.save(
            DailyPick(
                pickedOn = LocalDate.parse("2099-01-05"), repoId = 930001, source = PickSource.RISING,
                sourceRank = 1, stars = 150, gained = 10, usualDaily = 5.0, ratio = 3.0, gained7d = null, createdAt = now,
            ),
        )

        val pick = assertNotNull(dailyPickService.pickLatest(now))

        assertEquals(930002L, pick.repoId)
        assertEquals(PickSource.DAILY, pick.source)
        assertEquals(100, pick.gained)
        assertNull(pick.ratio)
    }

    @Test
    fun picksOnlyOncePerDay() {
        saveRisingAndSteady()

        assertNotNull(dailyPickService.pickLatest(now))
        assertNull(dailyPickService.pickLatest(now))
        assertEquals(1, pickRepository.count())
    }

    @Test
    fun picksNothingWithoutData() {
        assertNull(dailyPickService.pickLatest(now))
    }

    @Test
    fun recentShowsRepoInfo() {
        saveRisingAndSteady()
        dailyPickService.pickLatest(now)

        val items = dailyPickService.recent(10)

        assertEquals(1, items.size)
        assertEquals("octocat/pick-930001", items[0].fullName)
        assertEquals("rising", items[0].source)
        assertNull(items[0].descriptionKo)
        assertEquals(listOf("cli"), items[0].topics)
    }

    @Test
    fun savesKoreanDescription() {
        saveRisingAndSteady()
        given(translator.toKorean("repo 930001")).willReturn("리포 930001")

        val pick = assertNotNull(dailyPickService.pickLatest(now))

        assertEquals("리포 930001", pick.descriptionKo)
        assertEquals("리포 930001", dailyPickService.recent(1)[0].descriptionKo)
    }

    @Test
    fun savesForksAndGitHubExtras() {
        saveRisingAndSteady()
        given(gitHubClient.repoExtras("octocat/pick-930001")).willReturn(RepoExtras(openPrs = 7, openIssues = 12, sponsors = 3))

        val pick = assertNotNull(dailyPickService.pickLatest(now))

        assertEquals(0, pick.forksGained)
        assertEquals(0, pick.forksGained7d)
        assertEquals(7, pick.openPrs)
        assertEquals(12, pick.openIssues)
        assertEquals(3, pick.sponsors)
    }
}
