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
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class RisingServiceTest {

    @Autowired
    lateinit var risingService: RisingService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-01-09T01:00:00Z")
    private val base = "2099-01-01"
    private val before = "2099-01-08"
    private val today = "2099-01-09"

    @BeforeEach
    fun clear() {
        snapshotRepository.deleteAllInBatch()
    }

    private fun saveRepo(id: Long) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/rising-$id",
                description = null,
                language = "Kotlin",
                htmlUrl = "https://github.com/octocat/rising-$id",
                topics = emptyList(),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
    }

    private fun saveStars(id: Long, vararg stars: Pair<String, Int>) {
        saveRepo(id)
        stars.forEach { (day, count) ->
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

    @Test
    fun onlySuddenGrowthIsRising() {
        saveStars(920001, base to 100, before to 170, today to 270)
        saveStars(920002, base to 1000, before to 1700, today to 1800)
        saveStars(920003, base to 10, before to 10, today to 25)
        saveStars(920004, before to 100, today to 300)

        val result = risingService.rising(20)

        assertEquals(LocalDate.parse(before), result.from)
        assertEquals(LocalDate.parse(today), result.to)
        val item = result.items.single()
        assertEquals("octocat/rising-920001", item.fullName)
        assertEquals(100, item.gained)
        assertEquals(10.0, item.usualDaily)
        assertEquals(10.0, item.ratio)
    }

    @Test
    fun usualNearZeroDoesNotInflateRatio() {
        // 920002는 평소 0개라 예전에는 배율 30으로 맨 위였다. 이제 평소를 최소 3개로 봐서 배율 10이다.
        saveStars(920001, base to 100, before to 170, today to 270)
        saveStars(920002, base to 50, before to 50, today to 80)

        val result = risingService.rising(20)

        assertEquals(listOf("octocat/rising-920001", "octocat/rising-920002"), result.items.map { it.fullName })
        assertEquals(listOf(10.0, 10.0), result.items.map { it.ratio })
    }

    @Test
    fun sharpRiseOfSmallRepoCanLeadBigRepo() {
        // 작은 리포: 평소 하루 1개, 오늘 +80 (배율 26.7). 큰 리포: 평소 하루 60개, 오늘 +300 (배율 5).
        saveStars(920001, base to 10, before to 17, today to 97)
        saveStars(920002, base to 1000, before to 1420, today to 1720)

        val result = risingService.rising(20)

        assertEquals(listOf("octocat/rising-920001", "octocat/rising-920002"), result.items.map { it.fullName })
        assertEquals(listOf(26.7, 5.0), result.items.map { it.ratio })
    }

    @Test
    fun emptyWhenOnlyOneDayCollected() {
        saveStars(920001, today to 100)

        val result = risingService.rising(20)

        assertEquals(null, result.from)
        assertTrue(result.items.isEmpty())
    }
}
