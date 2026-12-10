package io.github.hiyuuna.trendtaker.pick

import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.RepoExtras
import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 실제 서버처럼 트랜잭션 없이 pickSafely를 부르고, DB에서 다시 읽어 값이 저장됐는지 본다.
 * 테스트 전체에 트랜잭션을 걸면 돌려받은 객체만 보게 되어, 저장이 빠지는 버그를 못 잡는다.
 */
@SpringBootTest
class DailyPickSaveTest {

    @Autowired
    lateinit var dailyPickService: DailyPickService

    @Autowired
    lateinit var pickRepository: DailyPickRepository

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    @MockitoBean
    lateinit var translator: CloudflareTranslator

    @MockitoBean
    lateinit var gitHubClient: GitHubClient

    private val now = Instant.parse("2099-01-09T01:00:00Z")
    private val repoIds = listOf(940001L, 940002L)

    @BeforeEach
    @AfterEach
    fun clear() {
        pickRepository.deleteAllInBatch()
        snapshotRepository.deleteAllInBatch()
        repoRepository.deleteAllById(repoIds)
    }

    private fun saveRepo(id: Long, vararg days: Triple<String, Int, Int>) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/save-$id",
                description = "repo $id",
                language = "Kotlin",
                htmlUrl = "https://github.com/octocat/save-$id",
                topics = listOf("cli"),
                fork = false,
                archived = false,
                createdAt = now,
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
        days.forEach { (day, stars, forks) ->
            snapshotRepository.save(
                RepoSnapshot(
                    repoId = id, capturedOn = LocalDate.parse(day), stars = stars,
                    forks = forks, openIssues = 0, capturedAt = now,
                ),
            )
        }
    }

    @Test
    fun pickSafelySavesTranslationForksAndGitHubExtras() {
        // 평소 하루 10개 → 최근 하루 100개: 급상승으로 뽑힌다
        saveRepo(940001, Triple("2099-01-01", 100, 10), Triple("2099-01-08", 170, 20), Triple("2099-01-09", 270, 25))
        saveRepo(940002, Triple("2099-01-01", 1000, 50), Triple("2099-01-08", 1700, 60), Triple("2099-01-09", 1800, 61))
        given(translator.toKorean("repo 940001")).willReturn("리포 940001")
        given(gitHubClient.repoExtras("octocat/save-940001")).willReturn(RepoExtras(openPrs = 7, openIssues = 12, sponsors = 3))

        assertNotNull(dailyPickService.pickSafely(now))

        // 후보 둘이 모두 뽑히고, 급상승 리포가 첫 번째 몫이 된다.
        assertEquals(2, pickRepository.count())
        val saved = pickRepository.findAll().single { it.slot == 1 }
        assertEquals(940001L, saved.repoId)
        assertEquals("리포 940001", saved.descriptionKo)
        assertEquals(5, saved.forksGained)
        assertEquals(15, saved.forksGained7d)
        assertEquals(7, saved.openPrs)
        assertEquals(12, saved.openIssues)
        assertEquals(3, saved.sponsors)
    }

    @Test
    fun fillMissingFillsOldPickWithoutOverwriting() {
        saveRepo(940001, Triple("2099-01-01", 100, 10), Triple("2099-01-08", 170, 20), Triple("2099-01-09", 270, 25))
        // 저장이 빠졌던 예전 몫: 포크와 GitHub 값은 비어 있고, 번역만 이미 있음
        pickRepository.save(
            DailyPick(
                pickedOn = LocalDate.parse("2099-01-09"), repoId = 940001, source = PickSource.RISING,
                sourceRank = 1, stars = 270, gained = 100, usualDaily = 10.0, ratio = 10.0, gained7d = 170,
                descriptionKo = "이미 있던 번역", createdAt = now,
            ),
        )
        given(gitHubClient.repoExtras("octocat/save-940001")).willReturn(RepoExtras(openPrs = 3, openIssues = 1, sponsors = 0))

        assertEquals(1, dailyPickService.fillMissing())

        val saved = pickRepository.findAll().single()
        assertEquals("이미 있던 번역", saved.descriptionKo)
        assertEquals(5, saved.forksGained)
        assertEquals(15, saved.forksGained7d)
        assertEquals(3, saved.openPrs)
        assertEquals(1, saved.openIssues)
        assertEquals(0, saved.sponsors)
    }

    @Test
    fun fillMissingSkipsWhenNothingCanBeFilled() {
        // 수집 기록도 GitHub 값도 없으면 바꿀 게 없으니 저장하지 않는다
        saveRepo(940001)
        pickRepository.save(
            DailyPick(
                pickedOn = LocalDate.parse("2099-01-09"), repoId = 940001, source = PickSource.DAILY,
                sourceRank = 1, stars = 270, gained = 100, usualDaily = null, ratio = null, gained7d = null, createdAt = now,
            ),
        )

        assertEquals(0, dailyPickService.fillMissing())
        assertNull(pickRepository.findAll().single().openPrs)
    }
}
