package io.github.hiyuuna.trendtaker.chronicle

import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.YearMonth

@WebMvcTest(ChronicleController::class)
class ChronicleControllerTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var chronicleService: ChronicleService

    @Test
    fun monthThatIsNotAMonthIsRejected() {
        mockMvc.get("/chronicle/2026-13").andExpect { status { isBadRequest() } }
        mockMvc.get("/chronicle/december").andExpect { status { isBadRequest() } }
    }

    @Test
    fun monthWithoutRecordsIsNotFound() {
        given(chronicleService.chapter(YearMonth.parse("2026-11"))).willReturn(null)

        mockMvc.get("/chronicle/2026-11").andExpect { status { isNotFound() } }
    }

    @Test
    fun dexIsNotMistakenForAMonth() {
        given(chronicleService.dex()).willReturn(ChronicleDex(0, null, null, emptyList()))

        mockMvc.get("/chronicle/dex").andExpect {
            status { isOk() }
            jsonPath("$.total") { value(0) }
        }
    }

    @Test
    fun heatIsNotMistakenForAMonth() {
        given(chronicleService.heat()).willReturn(null)

        mockMvc.get("/chronicle/heat").andExpect { status { isOk() } }
    }
}
