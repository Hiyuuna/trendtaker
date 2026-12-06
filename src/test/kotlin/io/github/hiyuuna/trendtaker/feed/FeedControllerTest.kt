package io.github.hiyuuna.trendtaker.feed

import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@WebMvcTest(FeedController::class)
class FeedControllerTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var feedService: FeedService

    @Test
    fun feedIsServedAsAtom() {
        given(feedService.weekly(null)).willReturn("<feed/>")

        mockMvc.get("/feed.xml").andExpect {
            status { isOk() }
            content { contentType("application/atom+xml;charset=UTF-8") }
            header { string("Cache-Control", "max-age=3600, public") }
            content { string("<feed/>") }
        }
    }

    @Test
    fun languageIsPassedToService() {
        given(feedService.weekly("Kotlin")).willReturn("<feed/>")

        mockMvc.get("/feed.xml?language=Kotlin").andExpect {
            status { isOk() }
            content { string("<feed/>") }
        }
    }

    @Test
    fun tooLongLanguageReturnsBadRequest() {
        mockMvc.get("/feed.xml?language=${"a".repeat(51)}").andExpect {
            status { isBadRequest() }
        }
    }
}
