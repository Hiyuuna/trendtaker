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
class TopicGroupServiceTest {

    @Autowired
    lateinit var topicGroupService: TopicGroupService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-01-09T01:00:00Z")

    private fun save(id: Long, topics: List<String>, before: Int, after: Int) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/topic-$id",
                description = null,
                language = null,
                htmlUrl = "https://github.com/octocat/topic-$id",
                topics = topics,
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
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
    fun weeklyTopReposAreGroupedByTopics() {
        snapshotRepository.deleteAllInBatch()
        save(920001, listOf("mcp", "llm"), 100, 400)
        save(920002, listOf("rust", "cli"), 100, 300)
        save(920003, listOf("mcp", "llm", "agent"), 100, 200)
        save(920004, listOf("game"), 100, 150)

        val result = topicGroupService.weekly()

        assertEquals(LocalDate.parse("2099-01-01"), result.from)
        assertEquals(LocalDate.parse("2099-01-09"), result.to)
        assertEquals(listOf("llm"), result.groups.map { it.name })
        assertEquals(listOf(1, 3), result.groups.single().repos.map { it.rank })
        assertEquals(
            listOf("octocat/topic-920001", "octocat/topic-920003"),
            result.groups.single().repos.map { it.fullName },
        )
    }
}
