package io.github.hiyuuna.trendtaker.pick

import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

@WebMvcTest(PickController::class)
class PickControllerTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var dailyPickService: DailyPickService

    private fun item(name: String, slot: Int, visibleFrom: Instant) = PickItem(
        pickedOn = LocalDate.parse("2099-01-09"), fullName = name, description = null, descriptionKo = null,
        language = null, topics = emptyList(), createdAt = Instant.parse("2099-01-01T00:00:00Z"),
        source = "daily", sourceRank = slot, stars = 100, gained = 10, usualDaily = null, ratio = null,
        gained7d = null, forksGained = null, forksGained7d = null, openPrs = null, openIssues = null, sponsors = null,
        slot = slot, visibleFrom = visibleFrom,
    )

    @Test
    fun slotNotYetOpenIsHidden() {
        val now = Instant.now()
        given(dailyPickService.recent(DailyPickService.MAX_READ)).willReturn(
            listOf(
                item("octocat/later", 2, now.plus(Duration.ofHours(3))),
                item("octocat/open", 1, now.minus(Duration.ofHours(3))),
            ),
        )

        mockMvc.get("/picks?limit=1").andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].fullName") { value("octocat/open") }
            jsonPath("$[0].slot") { value(1) }
        }
    }

    @Test
    fun limitIsCappedBeforeCachedCall() {
        given(dailyPickService.recent(DailyPickService.MAX_READ)).willReturn(emptyList())

        mockMvc.get("/picks?limit=9999").andExpect {
            status { isOk() }
            jsonPath("$") { isEmpty() }
        }
        verify(dailyPickService).recent(DailyPickService.MAX_READ)
    }

    @Test
    fun negativeLimitBecomesOne() {
        val opened = Instant.now().minus(Duration.ofHours(3))
        given(dailyPickService.recent(DailyPickService.MAX_READ))
            .willReturn(listOf(item("octocat/one", 2, opened), item("octocat/two", 1, opened)))

        mockMvc.get("/picks?limit=-5").andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(1) }
        }
    }
}
