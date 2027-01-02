package io.github.hiyuuna.trendtaker

import io.github.hiyuuna.trendtaker.collect.CollectRun
import io.github.hiyuuna.trendtaker.collect.CollectRunRepository
import io.github.hiyuuna.trendtaker.collect.CollectStatus
import io.github.hiyuuna.trendtaker.collect.CompleteDay
import io.github.hiyuuna.trendtaker.repo.DayCount
import io.github.hiyuuna.trendtaker.repo.RepoSnapshotRepository
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyCollection
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.info.BuildProperties
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.Properties

@WebMvcTest(StatusController::class)
@Import(StatusControllerTest.BuildInfo::class)
class StatusControllerTest(@Autowired val mockMvc: MockMvc) {

    @TestConfiguration
    class BuildInfo {
        @Bean
        fun buildProperties() = BuildProperties(Properties().apply { setProperty("version", "9.9.9") })
    }

    @MockitoBean
    lateinit var collectRunRepository: CollectRunRepository

    @MockitoBean
    lateinit var repoSnapshotRepository: RepoSnapshotRepository

    @MockitoBean
    lateinit var completeDay: CompleteDay

    @Test
    fun statusReturnsNameAndBuildVersion() {
        mockMvc.get("/status").andExpect {
            status { isOk() }
            jsonPath("$.name") { value("trendtaker") }
            jsonPath("$.version") { value("9.9.9") }
        }
    }

    @Test
    fun statusIsNeverCached() {
        mockMvc.get("/status").andExpect {
            status { isOk() }
            header { string("Cache-Control", "no-store") }
        }
    }

    @Test
    fun lastCollectIsEmptyBeforeFirstRun() {
        given(collectRunRepository.findTopByOrderByStartedAtDesc()).willReturn(null)

        mockMvc.get("/status").andExpect {
            status { isOk() }
            jsonPath("$.lastCollect") { doesNotExist() }
        }
    }

    @Test
    fun statusShowsLastCollectWithoutErrorText() {
        given(collectRunRepository.findTopByOrderByStartedAtDesc()).willReturn(
            CollectRun(
                startedAt = Instant.parse("2026-11-28T00:05:00Z"),
                status = CollectStatus.PARTIAL,
                finishedAt = Instant.parse("2026-11-28T00:07:12Z"),
                discovered = 100,
                tracked = 98,
                failed = 2,
                error = "search down",
            ),
        )

        mockMvc.get("/status").andExpect {
            status { isOk() }
            jsonPath("$.lastCollect.status") { value("PARTIAL") }
            jsonPath("$.lastCollect.startedAt") { value("2026-11-28T00:05:00Z") }
            jsonPath("$.lastCollect.finishedAt") { value("2026-11-28T00:07:12Z") }
            jsonPath("$.lastCollect.discovered") { value(100) }
            jsonPath("$.lastCollect.tracked") { value(98) }
            jsonPath("$.lastCollect.failed") { value(2) }
            jsonPath("$.lastCollect.error") { doesNotExist() }
        }
    }

    @Test
    fun staleWithoutSuccessfulCollect() {
        given(collectRunRepository.findTopByStatusInOrderByStartedAtDesc(anyCollection())).willReturn(null)

        mockMvc.get("/status").andExpect {
            status { isOk() }
            jsonPath("$.freshness.stale") { value(true) }
            jsonPath("$.freshness.lastSuccessAt") { doesNotExist() }
        }
    }

    @Test
    fun freshAfterRecentSuccess() {
        val finished = Instant.now().minus(Duration.ofHours(3))
        given(collectRunRepository.findTopByStatusInOrderByStartedAtDesc(anyCollection())).willReturn(
            CollectRun(startedAt = finished.minusSeconds(120), status = CollectStatus.SUCCEEDED, finishedAt = finished),
        )
        // 오늘 수집이 도는 중이라 스냅샷은 9일까지 있지만, 순위는 아직 8일 것을 보여 준다.
        given(repoSnapshotRepository.findLatestCapturedOn()).willReturn(LocalDate.parse("2026-12-09"))
        given(completeDay.latest()).willReturn(LocalDate.parse("2026-12-08"))

        mockMvc.get("/status").andExpect {
            status { isOk() }
            jsonPath("$.freshness.stale") { value(false) }
            jsonPath("$.freshness.dataDate") { value("2026-12-08") }
        }
    }

    @Test
    fun staleAfterOldSuccess() {
        val finished = Instant.now().minus(Duration.ofHours(30))
        given(collectRunRepository.findTopByStatusInOrderByStartedAtDesc(anyCollection())).willReturn(
            CollectRun(startedAt = finished.minusSeconds(120), status = CollectStatus.PARTIAL, finishedAt = finished),
        )

        mockMvc.get("/status").andExpect {
            status { isOk() }
            jsonPath("$.freshness.stale") { value(true) }
        }
    }

    @Test
    fun runsShowFailureRatioAndDuration() {
        given(collectRunRepository.findTop14ByOrderByStartedAtDesc()).willReturn(
            listOf(
                CollectRun(
                    startedAt = Instant.parse("2026-12-08T00:05:00Z"),
                    status = CollectStatus.PARTIAL,
                    finishedAt = Instant.parse("2026-12-08T00:15:30Z"),
                    tracked = 90,
                    failed = 10,
                    error = "secret detail",
                    githubRequests = 120,
                    githubNotModified = 80,
                ),
            ),
        )

        mockMvc.get("/status/runs").andExpect {
            status { isOk() }
            jsonPath("$[0].failureRatio") { value(0.1) }
            jsonPath("$[0].durationSeconds") { value(630) }
            jsonPath("$[0].error") { doesNotExist() }
            jsonPath("$[0].githubRequests") { value(120) }
            jsonPath("$[0].githubNotModified") { value(80) }
        }
    }

    @Test
    fun daysCountBackNinetyDaysFromLatestCollect() {
        val latest = LocalDate.parse("2026-12-12")
        given(repoSnapshotRepository.findLatestCapturedOn()).willReturn(latest)
        given(repoSnapshotRepository.countPerDaySince(latest.minusDays(89))).willReturn(
            listOf(DayCount(LocalDate.parse("2026-12-11"), 740), DayCount(latest, 767)),
        )

        mockMvc.get("/status/days").andExpect {
            status { isOk() }
            jsonPath("$[0].day") { value("2026-12-11") }
            jsonPath("$[1].count") { value(767) }
        }
    }

    @Test
    fun daysAreEmptyBeforeFirstCollect() {
        given(repoSnapshotRepository.findLatestCapturedOn()).willReturn(null)

        mockMvc.get("/status/days").andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(0) }
        }
    }
}
