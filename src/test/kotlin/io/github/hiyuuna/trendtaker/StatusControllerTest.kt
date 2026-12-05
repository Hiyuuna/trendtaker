package io.github.hiyuuna.trendtaker

import io.github.hiyuuna.trendtaker.collect.CollectRun
import io.github.hiyuuna.trendtaker.collect.CollectRunRepository
import io.github.hiyuuna.trendtaker.collect.CollectStatus
import org.junit.jupiter.api.Test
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
import java.time.Instant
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

    @Test
    fun statusReturnsNameAndBuildVersion() {
        mockMvc.get("/status").andExpect {
            status { isOk() }
            jsonPath("$.name") { value("trendtaker") }
            jsonPath("$.version") { value("9.9.9") }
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
}
