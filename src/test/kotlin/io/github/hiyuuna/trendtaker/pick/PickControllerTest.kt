package io.github.hiyuuna.trendtaker.pick

import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@WebMvcTest(PickController::class)
class PickControllerTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var dailyPickService: DailyPickService

    @Test
    fun limitIsCappedBeforeCachedCall() {
        given(dailyPickService.recent(DailyPickService.MAX_LIMIT)).willReturn(emptyList())

        mockMvc.get("/picks?limit=9999").andExpect {
            status { isOk() }
            jsonPath("$") { isEmpty() }
        }
        verify(dailyPickService).recent(DailyPickService.MAX_LIMIT)
    }

    @Test
    fun negativeLimitBecomesOne() {
        given(dailyPickService.recent(1)).willReturn(emptyList())

        mockMvc.get("/picks?limit=-5").andExpect {
            status { isOk() }
            jsonPath("$") { isEmpty() }
        }
        verify(dailyPickService).recent(1)
    }
}
