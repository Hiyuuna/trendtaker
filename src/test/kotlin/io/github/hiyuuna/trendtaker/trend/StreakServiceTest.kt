package io.github.hiyuuna.trendtaker.trend

import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.TestPropertySource
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
@TestPropertySource(
    properties = [
        "streak.rank=3",
        "streak.top-rank=1",
        "streak.min-daily=10",
        "streak.min-days=3",
        "streak.hold-days=2",
    ],
)
class StreakServiceTest {

    @Autowired
    lateinit var streakService: StreakService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-02-06T01:00:00Z")
    private val start = LocalDate.parse("2099-02-01")

    @BeforeEach
    fun clear() {
        snapshotRepository.deleteAllInBatch()
    }

    /** dayStars는 (며칠째, 별 수). */
    private fun save(id: Long, vararg dayStars: Pair<Int, Int>) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/streak-$id",
                description = null,
                language = "Kotlin",
                htmlUrl = "https://github.com/octocat/streak-$id",
                topics = emptyList(),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
        dayStars.forEach { (n, stars) ->
            snapshotRepository.save(
                RepoSnapshot(
                    repoId = id,
                    capturedOn = start.plusDays(n.toLong()),
                    stars = stars,
                    forks = 0,
                    openIssues = 0,
                    capturedAt = now,
                ),
            )
        }
    }

    private fun daily(id: Long, perDay: Int) = save(id, *(0..5).map { it to 1000 + it * perDay }.toTypedArray())

    @Test
    fun ranksDecideTiers() {
        daily(930001, 100) // 매일 1위
        daily(930002, 50) // 매일 2위
        daily(930003, 5) // 순위 안이지만 하루 10개가 안 된다
        // 1일째 스냅샷만 빠졌다. 2일째 기록이 하루 평균 40개로 1일째도 채운다.
        save(930004, 0 to 1000, 2 to 1080, 3 to 1120, 4 to 1160, 5 to 1200)
        snapshotRepository.flush()

        val result = streakService.streaks()
        val byName = result.items.associateBy { it.fullName }

        assertEquals(start.plusDays(5), result.day)
        assertEquals(StreakTier.TOP, byName.getValue("octocat/streak-930001").tier)
        assertEquals(5, byName.getValue("octocat/streak-930001").days)
        assertEquals(StreakTier.RANK, byName.getValue("octocat/streak-930002").tier)
        assertEquals(StreakTier.RANK, byName.getValue("octocat/streak-930004").tier)
        assertEquals(5, byName.getValue("octocat/streak-930004").days)
        assertTrue(byName.values.all { it.active })
        assertTrue("octocat/streak-930003" !in byName)
        assertEquals("octocat/streak-930001", result.items.first().fullName)
    }

    @Test
    fun emptyWithoutSnapshots() {
        val result = streakService.streaks()

        assertEquals(null, result.day)
        assertTrue(result.items.isEmpty())
    }
}
