package io.github.hiyuuna.trendtaker.chronicle

import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertNull

@SpringBootTest
@Transactional
class ChronicleServiceTest {

    @Autowired
    lateinit var chronicleService: ChronicleService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    @Autowired
    lateinit var jdbc: JdbcTemplate

    @Autowired
    lateinit var entityManager: EntityManager

    private val seen = Instant.parse("2099-05-01T01:00:00Z")
    private val first = 970001L
    private val second = 970002L

    private fun saveRepo(id: Long, language: String, topics: List<String>) {
        repoRepository.save(
            Repo(
                id = id, fullName = "octo/chron-$id", description = null, language = language,
                htmlUrl = "https://github.com/octo/chron-$id", topics = topics, fork = false, archived = false,
                createdAt = seen, pushedAt = null, firstSeenAt = seen, updatedAt = seen,
            ),
        )
    }

    private fun saveSnapshot(id: Long, day: String, stars: Int) {
        snapshotRepository.save(
            RepoSnapshot(repoId = id, capturedOn = LocalDate.parse(day), stars = stars, forks = 0, openIssues = 0, capturedAt = seen),
        )
    }

    private fun prepare() {
        saveRepo(first, "Kotlin", listOf("llm", "agent"))
        saveRepo(second, "Rust", emptyList())
        saveSnapshot(first, "2099-05-01", 100)
        saveSnapshot(second, "2099-05-01", 100)
        saveSnapshot(first, "2099-05-02", 130)
        saveSnapshot(second, "2099-05-02", 180)
        // 스냅샷은 JPA로 저장했고 연대기는 JdbcTemplate으로 읽고 쓴다. 한 트랜잭션 안이라 먼저 내보낸다.
        entityManager.flush()
    }

    @Test
    fun dayIsRecordedAsItWasRankedAndReadBackAsAChapter() {
        prepare()

        assertEquals(2, chronicleService.record(LocalDate.parse("2099-05-02")))

        val chapter = chronicleService.chapter(YearMonth.parse("2099-05"))!!
        assertEquals(listOf("octo/chron-$second"), chapter.champions.map { it.fullName })
        assertEquals(listOf(80), chapter.champions.map { it.gained })
        assertEquals(1, chapter.days)
        assertEquals(2, chapter.repos)
        // 5월에 처음 수집한 리포들이라 둘 다 이달에 등장한 리포다.
        assertEquals(listOf("octo/chron-$second", "octo/chron-$first"), chapter.newcomers.map { it.fullName })
        assertEquals(setOf("kotlin", "rust"), chapter.languages.map { it.name }.toSet())
        assertEquals(setOf("llm", "agent"), chapter.topics.map { it.name }.toSet())
    }

    @Test
    fun recordingTheSameDayAgainReplacesIt() {
        prepare()
        val day = LocalDate.parse("2099-05-02")
        chronicleService.record(day)

        chronicleService.record(day)

        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM chronicle_days WHERE day = '2099-05-02'", Int::class.java))
    }

    @Test
    fun dayWithoutCollectionIsNotRecordedFromAnotherDay() {
        prepare()

        // 5월 3일에는 수집이 없었다. 순위는 5월 2일 것을 돌려주지만 3일의 기록으로 적지 않는다.
        assertEquals(0, chronicleService.record(LocalDate.parse("2099-05-03")))
        assertNull(chronicleService.chapter(YearMonth.parse("2099-06")))
    }

    @Test
    fun dexListsEveryRecordedRepo() {
        prepare()
        chronicleService.record(LocalDate.parse("2099-05-02"))

        val mine = chronicleService.dex().entries.filter { it.fullName.startsWith("octo/chron-") }

        assertEquals(listOf("octo/chron-$second", "octo/chron-$first"), mine.map { it.fullName })
        assertEquals(listOf(1, 0), mine.map { it.wins })
    }

    @Test
    fun heatIsReadFromTheRecordedDays() {
        val last = LocalDate.parse("2099-06-20")
        for (ago in 0L..14L) {
            for (rank in 1..Chronicle.TOP) {
                jdbc.update(
                    "INSERT INTO chronicle_days (day, day_rank, repo_id, full_name, stars, gained) VALUES (?, ?, ?, ?, 1000, ?)",
                    java.sql.Date.valueOf(last.minusDays(ago)), rank, 980000L + rank, "octo/heat-$rank", if (ago == 0L) 50 else 100,
                )
            }
        }

        chronicleService.refreshHeat()

        assertEquals(DayHeat(last, HeatLevel.QUIET, 500, 1000, 0), chronicleService.heat())
    }
}
