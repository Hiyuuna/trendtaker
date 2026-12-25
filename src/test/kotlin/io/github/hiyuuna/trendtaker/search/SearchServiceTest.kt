package io.github.hiyuuna.trendtaker.search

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
class SearchServiceTest {

    @Autowired
    lateinit var searchService: SearchService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-04-10T01:00:00Z")
    private val yesterday = LocalDate.parse("2099-04-09")
    private val today = LocalDate.parse("2099-04-10")

    private fun saveRepo(id: Long, name: String, goneAt: Instant? = null) {
        repoRepository.save(
            Repo(
                id = id, fullName = name, description = "searchfix tool", language = "Kotlin",
                htmlUrl = "https://github.com/$name", topics = listOf("searchfix"), fork = false, archived = false,
                createdAt = now, firstSeenAt = now, updatedAt = now, goneAt = goneAt,
            ),
        )
    }

    private fun saveStars(id: Long, day: LocalDate, stars: Int) {
        snapshotRepository.save(RepoSnapshot(repoId = id, capturedOn = day, stars = stars, forks = 0, openIssues = 0, capturedAt = now))
    }

    @BeforeEach
    fun setUp() {
        snapshotRepository.deleteAllInBatch()
        // 오늘도 찍힌 리포
        saveRepo(961001, "octocat/searchfix-active")
        saveStars(961001, yesterday, 500)
        saveStars(961001, today, 620)
        // 쉬는 리포: 일주일 전에 마지막으로 찍혔고 오늘은 건너뛰었다
        saveRepo(961002, "octocat/searchfix-quiet")
        saveStars(961002, today.minusDays(7), 4300)
        // GitHub에서 사라진 리포
        saveRepo(961003, "octocat/searchfix-gone", goneAt = now)
        saveStars(961003, today.minusDays(3), 900)
        searchService.refresh()
    }

    @Test
    fun repoSkippedTodayKeepsItsLastStars() {
        val items = searchService.search("searchfix", 10, null).items.associateBy { it.fullName }

        // 오늘 찍히지 않았다고 별 0개로 보이면 안 된다. 마지막으로 찍힌 값을 보여 준다.
        assertEquals(4300, items.getValue("octocat/searchfix-quiet").stars)
        // 오늘 증가는 오늘 찍힌 리포만 안다.
        assertEquals(0, items.getValue("octocat/searchfix-quiet").gained)
        assertEquals(620, items.getValue("octocat/searchfix-active").stars)
        assertEquals(120, items.getValue("octocat/searchfix-active").gained)
    }

    @Test
    fun goneRepoIsNotSearchable() {
        val names = searchService.search("searchfix", 10, null).items.map { it.fullName }

        assertTrue("octocat/searchfix-gone" !in names)
        assertTrue(searchService.suggest("searchfix-g", 5).isEmpty())
    }

    @Test
    fun suggestionsAreOrderedByLastKnownStars() {
        // 쉬는 리포(4300)가 오늘 찍힌 리포(620)보다 별이 많으므로 자동완성에서 먼저 나온다.
        assertEquals(
            listOf("octocat/searchfix-quiet", "octocat/searchfix-active"),
            searchService.suggest("searchfix", 5),
        )
    }
}
