package io.github.hiyuuna.trendtaker.repo

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals

@SpringBootTest
@Transactional
class SnapshotThinnerTest {

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    private val now = Instant.parse("2099-01-01T00:00:00Z")

    private fun repo(id: Long) = repoRepository.save(
        Repo(
            id = id,
            fullName = "thin/repo$id",
            description = null,
            language = null,
            htmlUrl = "https://github.com/thin/repo$id",
            topics = emptyList(),
            fork = false,
            archived = false,
            createdAt = now,
            firstSeenAt = now,
            updatedAt = now,
        ),
    )

    private fun snap(repoId: Long, day: LocalDate) =
        snapshotRepository.save(RepoSnapshot(repoId, day, 1, 0, 0, now))

    @Test
    fun oldWeeksKeepOneRowPerRepoAndRecentDaysStay() {
        repo(990001)
        // 2001-01-01은 월요일. 첫 주 7일, 둘째 주 3일은 오래된 날짜, 마지막 2일은 최근 날짜.
        val monday = LocalDate.of(2001, 1, 1)
        (0L..6L).forEach { snap(990001, monday.plusDays(it)) }
        (7L..9L).forEach { snap(990001, monday.plusDays(it)) }
        val today = monday.plusDays(30)
        snap(990001, today.minusDays(1))
        snap(990001, today)

        val thinner = SnapshotThinner(snapshotRepository, enabled = true, keepDays = 14)
        val deleted = thinner.thin(today)

        assertEquals(6 + 2, deleted)
        val left = snapshotRepository.findByRepoIdOrderByCapturedOnAsc(990001).map { it.capturedOn }
        assertEquals(listOf(monday.plusDays(6), monday.plusDays(9), today.minusDays(1), today), left)
    }

    @Test
    fun disabledThinnerDeletesNothing() {
        repo(990002)
        val monday = LocalDate.of(2001, 1, 1)
        (0L..6L).forEach { snap(990002, monday.plusDays(it)) }

        SnapshotThinner(snapshotRepository, enabled = false, keepDays = 14).onCollectFinished()

        assertEquals(7, snapshotRepository.findByRepoIdOrderByCapturedOnAsc(990002).size)
    }
}
