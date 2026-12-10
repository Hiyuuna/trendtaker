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
        // 후보가 둘뿐이라 두 몫만 고르고, 두 번째 호출은 아무것도 더하지 않는다.
        assertEquals(2, pickRepository.count())
    }

    @Test
    fun picksUpToThreeReposPerDayRisingFirst() {
        saveRisingAndSteady()
        saveStars(930003, base to 500, before to 850, today to 900)
        saveStars(930004, base to 300, before to 510, today to 540)

        val first = assertNotNull(dailyPickService.pickLatest(now))

        val picks = pickRepository.findAll().sortedBy { it.slot }
        assertEquals(listOf(1, 2, 3), picks.map { it.slot })
        assertEquals(first.id, picks[0].id)
        assertEquals(930001L, picks[0].repoId)
        assertEquals(PickSource.RISING, picks[0].source)
        assertEquals(setOf(930002L, 930003L), picks.drop(1).map { it.repoId }.toSet())
        assertEquals(listOf(PickSource.DAILY, PickSource.DAILY), picks.drop(1).map { it.source })
        assertEquals(1, picks.map { it.pickedOn }.toSet().size)
    }

    @Test
    fun recentListsLaterSlotsFirst() {
        saveRisingAndSteady()
        saveStars(930003, base to 500, before to 850, today to 900)
        dailyPickService.pickLatest(now)

        val items = dailyPickService.recent(10)

        assertEquals(listOf(3, 2, 1), items.map { it.slot })
        assertEquals(now.plus(DailyPickService.SLOT_GAP.multipliedBy(2)), items[0].visibleFrom)
    }

    @Test
    fun namesOnListsPicksInSlotOrder() {
        saveRisingAndSteady()
        dailyPickService.pickLatest(now)

        assertEquals(listOf("octocat/pick-930001", "octocat/pick-930002"), dailyPickService.namesOn(LocalDate.parse(today)))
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

        assertEquals(2, items.size)
        val first = items.single { it.slot == 1 }
        assertEquals("octocat/pick-930001", first.fullName)
        assertEquals("rising", first.source)
        assertNull(first.descriptionKo)
        assertEquals(listOf("cli"), first.topics)
        assertEquals(now, first.visibleFrom)
    }

    @Test
    fun savesKoreanDescription() {
        saveRisingAndSteady()
        given(translator.toKorean("repo 930001")).willReturn("리포 930001")

        val pick = assertNotNull(dailyPickService.pickLatest(now))

        assertEquals("리포 930001", pick.descriptionKo)
        assertEquals("리포 930001", dailyPickService.recent(10).single { it.slot == 1 }.descriptionKo)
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
