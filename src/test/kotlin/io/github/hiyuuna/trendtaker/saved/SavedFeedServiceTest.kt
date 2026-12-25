package io.github.hiyuuna.trendtaker.saved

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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class SavedFeedServiceTest {

    @Autowired
    lateinit var savedFeedService: SavedFeedService

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-02-09T01:00:00Z")

    @BeforeEach
    fun clear() {
        snapshotRepository.deleteAllInBatch()
    }

    private fun save(id: Long, name: String, vararg stars: Pair<String, Int>) {
        repoRepository.save(
            Repo(
                id = id, fullName = name, description = "repo $id", language = "Kotlin",
                htmlUrl = "https://github.com/$name", topics = emptyList(), fork = false, archived = false,
                createdAt = now, firstSeenAt = now, updatedAt = now,
            ),
        )
        stars.forEach { (day, count) ->
            snapshotRepository.save(
                RepoSnapshot(repoId = id, capturedOn = LocalDate.parse(day), stars = count, forks = 0, openIssues = 0, capturedAt = now),
            )
        }
    }

    @Test
    fun savedRepoShowsDayAndWeekGainInRequestOrder() {
        save(960001, "octocat/first", "2099-02-02" to 100, "2099-02-08" to 150, "2099-02-09" to 200)
        save(960002, "octocat/second", "2099-02-08" to 10, "2099-02-09" to 12)

        val feed = savedFeedService.feed(listOf("octocat/second", "OctoCat/First"))

        assertEquals(LocalDate.parse("2099-02-09"), feed.date)
        assertEquals(listOf("octocat/second", "octocat/first"), feed.items.map { it.fullName })
        val first = feed.items[1]
        assertTrue(first.tracked)
        assertEquals(200, first.stars)
        assertEquals(50, first.gainedDay)
        assertEquals(100, first.gainedWeek)
        assertNull(feed.items[0].gainedWeek)
    }

    @Test
    fun untrackedRepoIsReturnedByNameOnly() {
        save(960001, "octocat/first", "2099-02-08" to 150, "2099-02-09" to 200)

        val feed = savedFeedService.feed(listOf("someone/unknown"))

        assertEquals("someone/unknown", feed.items.single().fullName)
        assertFalse(feed.items.single().tracked)
        assertNull(feed.items.single().stars)
    }

    @Test
    fun gainAcrossSkippedDaysIsCutToTheSpan() {
        // 8일 만에 다시 찍힌 리포. 그 사이 +400을 오늘 하루 증가로 보여 주지 않고 하루 평균 50으로 맞춘다.
        save(960003, "octocat/quiet", "2099-02-01" to 100, "2099-02-09" to 500)
        save(960001, "octocat/first", "2099-02-08" to 150, "2099-02-09" to 200)

        val item = savedFeedService.feed(listOf("octocat/quiet")).items.single()

        assertEquals(50, item.gainedDay)
        // 주간도 8일 치 +400을 7일 기준으로 맞춘다.
        assertEquals(350, item.gainedWeek)
    }

    @Test
    fun gainIsUnknownWithoutEarlierRecord() {
        assertNull(SavedFeedService.gain(100, null))
        assertEquals(0, SavedFeedService.gain(100, 100))
    }
}
