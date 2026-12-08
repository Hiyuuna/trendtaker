package io.github.hiyuuna.trendtaker.repo

import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.BDDMockito.given
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.LocalDate

@WebMvcTest(RepoHistoryController::class)
class RepoHistoryControllerTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var repoHistoryService: RepoHistoryService

    @Test
    fun historyReturnsPoints() {
        given(repoHistoryService.history("octocat/hello")).willReturn(
            RepoHistoryResponse(
                "octocat/hello",
                "https://github.com/octocat/hello",
                null,
                "Kotlin",
                listOf(HistoryPoint(LocalDate.parse("2026-12-01"), 100, 3)),
            ),
        )

        mockMvc.get("/repos/octocat/hello/history").andExpect {
            status { isOk() }
            jsonPath("$.fullName") { value("octocat/hello") }
            jsonPath("$.points[0].date") { value("2026-12-01") }
            jsonPath("$.points[0].stars") { value(100) }
        }
    }

    @Test
    fun unknownRepoReturnsNotFound() {
        mockMvc.get("/repos/octocat/nothing/history").andExpect {
            status { isNotFound() }
        }
    }

    @Test
    fun nameWithDotIsKept() {
        given(repoHistoryService.history("alesha-pro/llm.asm")).willReturn(
            RepoHistoryResponse("alesha-pro/llm.asm", "https://github.com/alesha-pro/llm.asm", null, null, emptyList()),
        )

        mockMvc.get("/repos/alesha-pro/llm.asm/history").andExpect {
            status { isOk() }
            jsonPath("$.fullName") { value("alesha-pro/llm.asm") }
        }
    }

    @Test
    fun impossiblyLongNameIsRejectedBeforeLookup() {
        mockMvc.get("/repos/octocat/${"a".repeat(RepoName.MAX_NAME_LENGTH + 1)}/history").andExpect {
            status { isNotFound() }
        }

        verify(repoHistoryService, never()).history(anyString())
    }
}
