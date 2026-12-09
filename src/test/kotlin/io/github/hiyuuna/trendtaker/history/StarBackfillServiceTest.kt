package io.github.hiyuuna.trendtaker.history

import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.GitHubRateLimitException
import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class StarBackfillServiceTest {

    @MockitoBean
    lateinit var gitHubClient: GitHubClient

    @Autowired
    lateinit var service: StarBackfillService

    @Autowired
    lateinit var store: StarHistoryStore

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-02-01T05:00:00Z")
    private val id = 940001L

    private fun saveRepo(stars: Int) {
        snapshotRepository.deleteAllInBatch()
        repoRepository.saveAndFlush(
            Repo(
                id = id,
                fullName = "octocat/backfill-test",
                description = null,
                language = null,
                htmlUrl = "https://github.com/octocat/backfill-test",
                topics = emptyList(),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
        snapshotRepository.saveAndFlush(
            RepoSnapshot(
                repoId = id,
                capturedOn = LocalDate.parse("2099-02-01"),
                stars = stars,
                forks = 0,
                openIssues = 0,
                capturedAt = now,
            ),
        )
    }

    @Test
    fun pastStarsAreFilledOncePerRepo() {
        saveRepo(stars = 250)
        given(gitHubClient.firstStarredAt("octocat/backfill-test", 1)).willReturn(Instant.parse("2099-01-01T00:00:00Z"))
        given(gitHubClient.firstStarredAt("octocat/backfill-test", 2)).willReturn(Instant.parse("2099-01-10T00:00:00Z"))
        given(gitHubClient.firstStarredAt("octocat/backfill-test", 3)).willReturn(Instant.parse("2099-01-20T00:00:00Z"))

        val result = service.run(now)!!

        assertEquals(1, result.repos)
        assertEquals(3, result.requests)
        assertEquals(listOf(1, 101, 201), store.points(id).map { it.stars })
        assertTrue(store.targets(10).none { it.repoId == id })
    }

    @Test
    fun rateLimitStopsWithoutMarkingRepoAsFilled() {
        saveRepo(stars = 150)
        given(gitHubClient.firstStarredAt(anyString(), anyInt())).willThrow(GitHubRateLimitException(now.plusSeconds(60)))

        val result = service.run(now)!!

        assertTrue(result.stoppedByRateLimit)
        assertEquals(0, result.repos)
        assertTrue(store.targets(10).any { it.repoId == id })
    }
}
