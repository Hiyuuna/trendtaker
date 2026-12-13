package io.github.hiyuuna.trendtaker.collect

import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.LocalDate

@WebMvcTest(UntrackedController::class)
class UntrackedControllerTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var untrackedService: UntrackedService

    @Test
    fun reasonsAreCountedWithoutRepoNames() {
        given(untrackedService.untracked()).willReturn(
            UntrackedResponse(
                day = LocalDate.parse("2026-12-12"),
                repos = 841,
                captured = 767,
                reasons = listOf(
                    UntrackedCount(UntrackedReason.QUIET, 0),
                    UntrackedCount(UntrackedReason.FAILED, 0),
                    UntrackedCount(UntrackedReason.RATE_LIMITED, 0),
                    UntrackedCount(UntrackedReason.NEW, 2),
                ),
                gone = 74,
            ),
        )

        mockMvc.get("/status/untracked").andExpect {
            status { isOk() }
            jsonPath("$.captured") { value(767) }
            jsonPath("$.reasons[0].reason") { value("QUIET") }
            jsonPath("$.reasons[3].reason") { value("NEW") }
            jsonPath("$.gone") { value(74) }
        }
    }
}
