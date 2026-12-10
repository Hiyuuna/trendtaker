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

@SpringBootTest
@Transactional
class OwnerRankServiceTest {

    @Autowired
    lateinit var ownerRankService: OwnerRankService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-01-09T01:00:00Z")

    private fun save(id: Long, fullName: String, ownerType: String?, before: Int, after: Int) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = fullName,
                description = null,
                language = null,
                htmlUrl = "https://github.com/$fullName",
                topics = emptyList(),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
                ownerType = ownerType,
            ),
        )
        listOf("2099-01-01" to before, "2099-01-09" to after).forEach { (day, stars) ->
            snapshotRepository.save(
                RepoSnapshot(
                    repoId = id,
                    capturedOn = LocalDate.parse(day),
                    stars = stars,
                    forks = 0,
                    openIssues = 0,
                    capturedAt = now,
                ),
            )
        }
    }

    @Test
    fun weeklyRanksOwnersByStarsAndByGain() {
        snapshotRepository.deleteAllInBatch()
        save(930001, "bigcorp/app", "Organization", 9000, 9100)
        save(930002, "bigcorp/sdk", "Organization", 4000, 4050)
        save(930003, "octocat/hello", "User", 1000, 1900)

        val result = ownerRankService.weekly()

        assertEquals(LocalDate.parse("2099-01-01"), result.from)
        assertEquals(LocalDate.parse("2099-01-09"), result.to)
        assertEquals(listOf("bigcorp", "octocat"), result.hot.map { it.login })
        assertEquals(13150, result.hot.first().stars)
        assertEquals(listOf("octocat", "bigcorp"), result.rising.map { it.login })
        assertEquals(900, result.rising.first().gained)
        assertEquals(listOf("octocat"), result.hotPeople.map { it.login })
        assertEquals(listOf("octocat"), result.risingPeople.map { it.login })
    }

    @Test
    fun weeklyIsEmptyWithoutSnapshots() {
        snapshotRepository.deleteAllInBatch()

        val result = ownerRankService.weekly()

        assertEquals(emptyList(), result.hot)
        assertEquals(emptyList(), result.rising)
    }
}
