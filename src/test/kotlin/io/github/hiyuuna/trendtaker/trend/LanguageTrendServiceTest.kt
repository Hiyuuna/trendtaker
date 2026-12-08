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

@SpringBootTest
@Transactional
class LanguageTrendServiceTest {

    @Autowired
    lateinit var languageTrendService: LanguageTrendService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-01-15T01:00:00Z")

    private fun save(
        id: Long,
        language: String?,
        stars: List<Int>,
        days: List<String> = listOf("2099-01-01", "2099-01-08", "2099-01-15"),
    ) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/lang-$id",
                description = null,
                language = language,
                htmlUrl = "https://github.com/octocat/lang-$id",
                topics = emptyList(),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
        days.zip(stars).forEach { (day, count) ->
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

    @BeforeEach
    fun setUp() {
        snapshotRepository.deleteAllInBatch()
    }

    @Test
    fun countsThisWeekAgainstLastWeek() {
        save(940001, "Kotlin", listOf(100, 200, 300))
        save(940002, "Kotlin", listOf(100, 120, 220))
        save(940003, "Rust", listOf(100, 200, 250))
        save(940004, null, listOf(100, 150, 300))
        // 지난주에는 기록이 없어 이번 주에만 잡히는 리포
        save(940005, "Rust", listOf(100, 400), days = listOf("2099-01-08", "2099-01-15"))

        val result = languageTrendService.weekly()

        assertEquals(LocalDate.parse("2099-01-08"), result.from)
        assertEquals(LocalDate.parse("2099-01-15"), result.to)
        assertEquals(LocalDate.parse("2099-01-01"), result.previousFrom)
        assertEquals(
            listOf(LanguageTrend("Kotlin", 2, 2), LanguageTrend("Rust", 2, 1)),
            result.languages,
        )
    }

    @Test
    fun previousCountIsNullWithoutLastWeek() {
        save(940011, "Go", listOf(100, 200), days = listOf("2099-01-01", "2099-01-08"))

        val result = languageTrendService.weekly()

        assertEquals(listOf(LanguageTrend("Go", 1, null)), result.languages)
    }
}
