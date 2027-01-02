package io.github.hiyuuna.trendtaker.repo


import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import kotlin.test.assertEquals

@SpringBootTest
@Transactional
class RepoRepositoryTest {

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Test
    fun savedRepoCanBeReadBack() {
        val now = Instant.now()
        val repo = Repo(
            id = 1,
            fullName = "octocat/hello-world",
            description = null,
            language = "Kotlin",
            htmlUrl = "https://github.com/octocat/hello-world",
            topics = listOf("kotlin", "spring"),
            fork = false,
            archived = false,
            createdAt = now,
            firstSeenAt = now,
            updatedAt = now,
        )

        repoRepository.saveAndFlush(repo)
        val found = repoRepository.findById(1).orElseThrow()

        assertEquals("octocat/hello-world", found.fullName)
        assertEquals(listOf("kotlin", "spring"), found.topics)
    }

    @Test
    fun nameIsFoundWithoutMatchingCase() {
        val now = Instant.now()
        repoRepository.saveAndFlush(
            Repo(
                id = 2,
                fullName = "OctoCat/Case-Check",
                description = null,
                language = "Kotlin",
                htmlUrl = "https://github.com/OctoCat/Case-Check",
                topics = emptyList(),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )

        assertEquals(2L, repoRepository.findFirstByFullNameOrderByUpdatedAtDesc("octocat/case-CHECK")?.id)
        assertEquals(listOf(2L), repoRepository.findAllByFullNames(listOf("octocat/case-check", "octocat/none")).map { it.id })
    }
}