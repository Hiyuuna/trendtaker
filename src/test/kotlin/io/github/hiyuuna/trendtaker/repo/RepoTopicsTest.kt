package io.github.hiyuuna.trendtaker.repo

import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import kotlin.test.assertEquals

/** 토픽을 repo_topics 테이블로 옮긴 뒤에도 순서가 지켜지고, 바꾸면 그대로 반영되는지 본다. */
@SpringBootTest
@Transactional
class RepoTopicsTest {

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var entityManager: EntityManager

    private val id = 950001L
    private val now = Instant.parse("2026-12-09T00:00:00Z")

    private fun save(topics: List<String>) = repoRepository.save(
        Repo(
            id = id, fullName = "octocat/topics", description = null, language = "Kotlin",
            htmlUrl = "https://github.com/octocat/topics", topics = topics, fork = false, archived = false,
            createdAt = now, firstSeenAt = now, updatedAt = now,
        ),
    )

    private fun reload(): Repo {
        entityManager.flush()
        entityManager.clear()
        return repoRepository.findById(id).get()
    }

    @Test
    fun topicsKeepGitHubOrder() {
        save(listOf("kotlin", "cli", "github"))

        assertEquals(listOf("kotlin", "cli", "github"), reload().topics)
    }

    @Test
    fun changedTopicsReplaceOldRows() {
        save(listOf("kotlin", "cli"))
        val repo = reload()

        repo.topics = listOf("llm")
        repoRepository.save(repo)

        assertEquals(listOf("llm"), reload().topics)
        val rows = entityManager.createNativeQuery("SELECT COUNT(*) FROM repo_topics WHERE repo_id = :id")
            .setParameter("id", id).singleResult as Number
        assertEquals(1, rows.toInt())
    }

    @Test
    fun repoWithoutTopicsLoadsEmptyList() {
        save(emptyList())

        assertEquals(emptyList(), reload().topics)
    }
}
