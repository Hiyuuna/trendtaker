package io.github.hiyuuna.trendtaker.ai

import io.github.hiyuuna.trendtaker.collect.CollectRun
import io.github.hiyuuna.trendtaker.collect.CollectRunRepository
import io.github.hiyuuna.trendtaker.collect.CollectStatus
import io.github.hiyuuna.trendtaker.github.GitHubClient
import io.github.hiyuuna.trendtaker.github.GitHubRelease
import io.github.hiyuuna.trendtaker.repo.Repo
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.repo.RepoSnapshot
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.willReturn
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@SpringBootTest
@Transactional
class AiWeeklySummaryServiceTest {

    @Autowired
    lateinit var weeklyService: AiWeeklySummaryService

    @Autowired
    lateinit var weeklyController: AiWeeklySummaryController

    @Autowired
    lateinit var weeklyRepository: AiWeeklySummaryRepository

    @Autowired
    lateinit var itemRepository: AiWeeklyItemRepository

    @Autowired
    lateinit var summaryRepository: AiSummaryRepository

    @Autowired
    lateinit var repoRepository: RepoRepository

    @Autowired
    lateinit var snapshotRepository: RepoSnapshotRepository

    @Autowired
    lateinit var collectRunRepository: CollectRunRepository

    @MockitoBean
    lateinit var aiChatClient: AiChatClient

    @MockitoBean
    lateinit var gitHubClient: GitHubClient

    @MockitoBean
    lateinit var failureAlert: AiFailureAlert

    private val now = Instant.parse("2099-03-11T03:00:00Z")

    // 2099-03-04와 03-11은 수요일, 03-13은 같은 주 금요일, 03-16은 다음 주 월요일이다.
    private val from = LocalDate.parse("2099-03-04")
    private val to = LocalDate.parse("2099-03-11")
    private val ids = listOf(940001L, 940002L, 940003L, 940004L)

    // 03-11까지의 별 수. 주간 증가는 800, 300, 100, 40이다.
    private val stars = listOf(100 to 900, 50 to 350, 10 to 110, 5 to 45)

    // Mockito의 eq()와 capture()는 null을 돌려줘서, null을 받지 않는 Kotlin String 자리에 넣으면 NPE가 난다.
    private fun model(name: String): String = eq(name) ?: name

    private fun item(id: Long, gained: Int) =
        """{"repo":"octocat/week-$id","body":"octocat/week-$id 리포는 터미널에서 쓰는 도구입니다. 이번 주에 별이 ${gained}개 늘었고, 이유로 볼 만한 변화는 보이지 않습니다.","body_en":"octocat/week-$id is a terminal tool. It gained $gained stars this week.","signals":["description","stars_gained_week"]}"""

    private fun answer(vararg gains: Int) =
        """{"intro":"이번 주에는 cli 도구가 상위권에 여럿 올랐습니다.","intro_en":"CLI tools filled the top of the ranking this week.","items":[${
            gains.mapIndexed { index, gained -> item(ids[index], gained) }.joinToString(",")
        }]}"""

    private val good = answer(800, 300, 100, 40)

    @BeforeEach
    fun setUp() {
        snapshotRepository.deleteAllInBatch()
        collectRunRepository.deleteAllInBatch()
        itemRepository.deleteAllInBatch()
        weeklyRepository.deleteAllInBatch()
        given(aiChatClient.enabled).willReturn(true)
        given(aiChatClient.model).willReturn("main-model")
        given(aiChatClient.fallbackModel).willReturn("backup-model")
        given(gitHubClient.latestRelease(anyString())).willReturn(GitHubRelease(tagName = "v2.0", publishedAt = Instant.parse("2099-03-10T10:00:00Z")))
        given(gitHubClient.readmeHead(anyString(), anyInt())).willReturn("# Week\nA terminal tool.")
        stars.forEachIndexed { index, (before, after) ->
            saveRepo(ids[index])
            saveStars(ids[index], from, before)
            saveStars(ids[index], to, after)
        }
    }

    private fun saveRepo(id: Long) {
        repoRepository.save(
            Repo(
                id = id,
                fullName = "octocat/week-$id",
                description = "tool $id",
                language = "Rust",
                htmlUrl = "https://github.com/octocat/week-$id",
                topics = listOf("cli", "terminal"),
                fork = false,
                archived = false,
                createdAt = Instant.parse("2099-02-20T00:00:00Z"),
                firstSeenAt = now,
                updatedAt = now,
            ),
        )
    }

    private fun saveStars(id: Long, day: LocalDate, count: Int) {
        snapshotRepository.save(RepoSnapshot(repoId = id, capturedOn = day, stars = count, forks = 1, openIssues = 0, capturedAt = now))
    }

    /** 03-11과 같은 별 수로 하루를 더 찍는다. 주간 증가가 그대로라 같은 답이 검사를 통과한다. */
    private fun saveDay(day: LocalDate) {
        stars.forEachIndexed { index, (_, after) -> saveStars(ids[index], day, after) }
    }

    @Test
    fun failureOfEveryModelIsReported() {
        given(aiChatClient.complete(anyString(), anyString(), anyString())).willThrow(IllegalStateException("down"))

        weeklyService.generate(now)

        verify(failureAlert).report(AiWeeklySummaryService.ALERT_KIND, "IllegalStateException")
    }

    @Test
    fun recoveryOnRetryIsNotReported() {
        given(aiChatClient.complete(model("main-model"), anyString(), anyString()))
            .willThrow(IllegalStateException("down"))
            .willReturn(good)

        weeklyService.generate(now)

        verifyNoInteractions(failureAlert)
    }

    @Test
    fun weeklyReportIsSavedWithItsPeriodAndItems() {
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(good)

        assertTrue(weeklyService.generate(now))

        verify(aiChatClient, times(1)).complete(model("main-model"), anyString(), anyString())
        val saved = weeklyRepository.findTopByOrderByWeekToDesc()!!
        assertEquals(from, saved.weekFrom)
        assertEquals(to, saved.weekTo)
        assertEquals("main-model", saved.model)
        val shown = weeklyController.latest(to)
        assertEquals(from, shown.from)
        assertEquals(saved.intro, shown.intro)
        assertEquals(listOf(1, 2, 3, 4), shown.items.map { it.rank })
        assertEquals("octocat/week-940001", shown.items[0].fullName)
        assertEquals(800, shown.items[0].starsGained)
        assertEquals(listOf("description", "stars_gained_week"), shown.items[0].signals)
    }

    @Test
    fun promptCarriesEvidenceForEachRepo() {
        // 주 중간(03-10)에 하루 치가 더 있으면 날짜별 증가와 몰린 날이 넘어간다. 그 주에 쓴 일간 요약도 넘어간다.
        saveStars(ids[0], LocalDate.parse("2099-03-09"), 150)
        saveStars(ids[0], LocalDate.parse("2099-03-10"), 250)
        summaryRepository.save(
            AiSummary(ids[0], LocalDate.parse("2099-03-10"), "어제 v2.0 릴리스가 나왔습니다. 하루에 별이 많이 늘었습니다.", "latest_release", "main-model", now),
        )
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(good)
        val user = ArgumentCaptor.forClass(String::class.java)

        weeklyService.generate(now)

        verify(aiChatClient).complete(model("main-model"), anyString(), user.capture() ?: "")
        assertTrue(user.value.contains("\"stars_gained_week\":800"))
        assertTrue(user.value.contains("\"stars_gained_week\":40"))
        // 03-10: 150 -> 250, 03-11: 250 -> 900. 몰린 날은 03-11이다.
        assertTrue(user.value.contains("\"peak_day\":\"2099-03-11\""))
        assertTrue(user.value.contains("\"peak_day_stars_gained\":650"))
        assertTrue(user.value.contains("\"latest_release\":\"v2.0\""))
        assertTrue(user.value.contains("A terminal tool."))
        assertTrue(user.value.contains("어제 v2.0 릴리스가 나왔습니다."))
        // 네 리포 모두에 붙은 토픽이 분야 탭과 같은 계산으로 넘어간다.
        assertTrue(user.value.contains("\"repos_this_week\":4"))
    }

    @Test
    fun sameWeekDoesNotCallAgain() {
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(good)
        weeklyService.generate(now)
        // 같은 주 금요일에 수집이 또 끝나도 다시 쓰지 않는다.
        saveDay(LocalDate.parse("2099-03-13"))

        assertFalse(weeklyService.generate(now))

        verify(aiChatClient, times(1)).complete(model("main-model"), anyString(), anyString())
        assertEquals(1, weeklyRepository.count())
    }

    @Test
    fun nextWeekIsWrittenAfterItsFirstCollection() {
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(good)
        weeklyService.generate(now)
        val monday = LocalDate.parse("2099-03-16")
        saveDay(monday)

        assertTrue(weeklyService.generate(now))

        assertEquals(2, weeklyRepository.count())
        assertEquals(monday, weeklyRepository.findTopByOrderByWeekToDesc()!!.weekTo)
    }

    @Test
    fun itemThatFailsChecksIsLeftOut() {
        // 4위 단락이 보낸 적 없는 숫자(999)를 쓰면 그 단락만 빠지고, 나머지 셋으로 리포트를 낸다.
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(answer(800, 300, 100, 999))

        assertTrue(weeklyService.generate(now))

        assertEquals(listOf(1, 2, 3), weeklyController.latest(to).items.map { it.rank })
    }

    @Test
    fun reportThatFailsChecksIsNotSavedAndFallbackIsTried() {
        // 통과한 단락이 둘뿐이면 세 번 모두 버려지고, 그 주는 글 없이 순위표만 보인다.
        given(aiChatClient.complete(anyString(), anyString(), anyString())).willReturn(answer(800, 300, 998, 999))

        assertFalse(weeklyService.generateSafely(now))

        verify(aiChatClient, times(2)).complete(model("main-model"), anyString(), anyString())
        verify(aiChatClient, times(1)).complete(model("backup-model"), anyString(), anyString())
        assertEquals(0, weeklyRepository.count())
        assertTrue(weeklyController.latest(to).items.isEmpty())
    }

    @Test
    fun failedWeekIsTriedAgainAtTheNextCollection() {
        given(aiChatClient.complete(anyString(), anyString(), anyString())).willThrow(IllegalStateException("503"))
        assertFalse(weeklyService.generateSafely(now))
        saveDay(LocalDate.parse("2099-03-13"))
        // 예외를 던지게 해 둔 자리를 given(...)으로 다시 정하면 그 호출 자체가 예외를 던져서, willReturn을 앞에 쓴다.
        willReturn(good).given(aiChatClient).complete(anyString(), anyString(), anyString())

        assertTrue(weeklyService.generateSafely(now))

        assertEquals(LocalDate.parse("2099-03-13"), weeklyRepository.findTopByOrderByWeekToDesc()!!.weekTo)
    }

    @Test
    fun reportWaitsWhenTheCollectionWasNotReliable() {
        // 월요일 수집이 한도로 멈췄으면 그 순위로 일주일짜리 글을 만들지 않는다. 다음 수집이 온전하면 그때 만든다.
        collectRunRepository.save(
            CollectRun(startedAt = now, status = CollectStatus.PARTIAL, finishedAt = now, tracked = 10, failed = 0, stoppedByRateLimit = true),
        )
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(good)

        assertFalse(weeklyService.generate(now))
        verify(aiChatClient, never()).complete(anyString(), anyString(), anyString())
        assertEquals(0, weeklyRepository.count())

        collectRunRepository.save(CollectRun(startedAt = now.plusSeconds(3600), status = CollectStatus.SUCCEEDED, finishedAt = now.plusSeconds(3700)))
        assertTrue(weeklyService.generate(now))
    }

    @Test
    fun disabledAiSendsNothing() {
        given(aiChatClient.enabled).willReturn(false)

        assertFalse(weeklyService.generate(now))

        verify(aiChatClient, never()).complete(anyString(), anyString(), anyString())
        verify(gitHubClient, never()).readmeHead(anyString(), anyInt())
    }

    @Test
    fun oldReportIsNotShownOverANewRanking() {
        given(aiChatClient.complete(model("main-model"), anyString(), anyString())).willReturn(good)
        weeklyService.generate(now)

        assertEquals(to, weeklyController.latest(to.plusDays(AiWeeklySummaryController.STALE_DAYS)).to)
        assertTrue(weeklyController.latest(to.plusDays(AiWeeklySummaryController.STALE_DAYS + 1)).items.isEmpty())
    }
}
