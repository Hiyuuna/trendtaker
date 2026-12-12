package io.github.hiyuuna.trendtaker.repo

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals

@SpringBootTest
@Transactional
class RepoSnapshotDayCountTest {

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-02-01T01:00:00Z")

    @BeforeEach
    fun clear() {
        snapshotRepository.deleteAllInBatch()
    }

    private fun save(id: Long, vararg days: String) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/days-$id",
                description = null,
                language = "Kotlin",
                htmlUrl = "https://github.com/octocat/days-$id",
                topics = emptyList(),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
        days.forEach {
            snapshotRepository.save(
                RepoSnapshot(repoId = id, capturedOn = LocalDate.parse(it), stars = 1, forks = 0, openIssues = 0, capturedAt = now),
            )
        }
    }

    @Test
    fun countsReposPerDayFromSinceInDateOrder() {
        save(930001, "2099-01-30", "2099-01-31", "2099-02-01")
        save(930002, "2099-01-31", "2099-02-01")
        save(930003, "2099-02-01")

        val result = snapshotRepository.countPerDaySince(LocalDate.parse("2099-01-31"))

        assertEquals(
            listOf(DayCount(LocalDate.parse("2099-01-31"), 2), DayCount(LocalDate.parse("2099-02-01"), 3)),
            result,
        )
    }
}
