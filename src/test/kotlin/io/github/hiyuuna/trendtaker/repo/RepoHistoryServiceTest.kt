package io.github.hiyuuna.trendtaker.repo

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
class RepoHistoryServiceTest {

    @Autowired
    lateinit var repoHistoryService: RepoHistoryService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-01-03T01:00:00Z")
    private val id = 930001L

    private fun saveRepo() {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/history-test",
                description = "history",
                language = "Kotlin",
                htmlUrl = "https://github.com/octocat/history-test",
                topics = emptyList(),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
    }

    private fun saveSnapshot(day: String, stars: Int, forks: Int) {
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
    fun pointsAreSortedByDate() {
        saveRepo()
        saveSnapshot("2099-01-03", 130, 5)
        saveSnapshot("2099-01-01", 100, 3)
        saveSnapshot("2099-01-02", 110, 4)

        val result = repoHistoryService.history("octocat/history-test")!!

        assertEquals(listOf("2099-01-01", "2099-01-02", "2099-01-03"), result.points.map { it.date.toString() })
        assertEquals(listOf(100, 110, 130), result.points.map { it.stars })
        assertEquals(listOf(3, 4, 5), result.points.map { it.forks })
    }

    @Test
    fun nameIsMatchedIgnoringCase() {
        saveRepo()

        val result = repoHistoryService.history("OctoCat/History-Test")!!

        assertEquals("octocat/history-test", result.fullName)
    }

    @Test
    fun unknownRepoReturnsNull() {
        assertNull(repoHistoryService.history("octocat/does-not-exist-930001"))
    }
}
