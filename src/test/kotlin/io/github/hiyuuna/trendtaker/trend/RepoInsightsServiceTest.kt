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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class RepoInsightsServiceTest {

    @Autowired
    lateinit var service: RepoInsightsService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-02-01T01:00:00Z")
    private val start = LocalDate.parse("2099-01-01")

    private fun save(id: Long, name: String, description: String, topics: List<String>, daily: List<Int>) {
        repoRepository.save(
            Repo(
                id = id, fullName = name, description = description, language = "Kotlin",
                htmlUrl = "https://github.com/$name", topics = topics, fork = false, archived = false,
                createdAt = now, firstSeenAt = now, updatedAt = now,
            ),
        )
        var stars = 1000
        snapshotRepository.save(RepoSnapshot(repoId = id, capturedOn = start, stars = stars, forks = 0, openIssues = 0, capturedAt = now))
        daily.forEachIndexed { i, gained ->
            stars += gained
            snapshotRepository.save(
                RepoSnapshot(repoId = id, capturedOn = start.plusDays(i + 1L), stars = stars, forks = 0, openIssues = 0, capturedAt = now),
            )
        }
    }

    @BeforeEach
    fun setUp() {
        snapshotRepository.deleteAllInBatch()
        // 열흘 동안 하루 10개 안팎으로 늘다가 마지막 사흘 급상승
        save(950001, "octocat/insight-main", "Agent toolkit for LLM apps", listOf("insight-llm", "insight-agent"),
            listOf(10, 11, 9, 10, 12, 10, 9, 11, 10, 10, 60, 80, 90))
        save(950002, "someone/insight-main-mirror", "Agent toolkit for LLM apps mirror", listOf("insight-llm"), List(13) { 1 })
        save(950003, "octocat/insight-other", "Game engine", listOf("insight-game"), List(13) { 1 })
    }

    @Test
    fun insightsFindRiseSimilarAndMirror() {
        val result = assertNotNull(service.insights("OCTOCAT/insight-main"))

        assertEquals(13, result.dailyGains.size)
        assertEquals(LocalDate.parse("2099-01-12"), result.risingSince)
        assertTrue(result.forecastTomorrow!! > 50)
        assertTrue(result.acceleration!! > 0)
        assertEquals(listOf("someone/insight-main-mirror"), result.similar)
        assertEquals(listOf("someone/insight-main-mirror"), result.duplicates)
    }

    @Test
    fun goneRepoIsNotSuggestedAsSimilarOrMirror() {
        // GitHub에서 사라진 미러는 비슷한 리포나 미러 목록에 넣지 않는다.
        val mirror = repoRepository.findById(950002).orElseThrow()
        mirror.goneAt = now
        repoRepository.save(mirror)

        val result = assertNotNull(service.insights("octocat/insight-main"))

        assertEquals(emptyList(), result.similar)
        assertEquals(emptyList(), result.duplicates)
    }

    @Test
    fun riseThatCooledDownLongAgoIsNotReportedAsRising() {
        // 추적 둘째 주에 사흘 떴다가 식은 뒤 35일째 조용한 리포. 지금 뜨는 중이 아니므로 급상승 시작일이 없어야 한다.
        save(950010, "octocat/insight-cooled", "Old spike", listOf("insight-old"),
            List(7) { 10 } + List(3) { 100 } + List(35) { 10 })

        val result = assertNotNull(service.insights("octocat/insight-cooled"))

        assertNull(result.risingSince)
    }

    @Test
    fun unknownRepoHasNoInsights() {
        assertNull(service.insights("nobody/none"))
    }

    @Test
    fun missingDaysAreSpreadEvenly() {
        val gains = RepoInsightsService.dailyGains(
            listOf(LocalDate.parse("2099-01-01") to 100, LocalDate.parse("2099-01-04") to 130),
        )

        assertEquals(listOf(DailyGain(LocalDate.parse("2099-01-04"), 10.0)), gains)
    }
}
