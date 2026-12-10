package io.github.hiyuuna.trendtaker.saved

import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyList
import org.mockito.BDDMockito.given
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post

@WebMvcTest(SavedFeedController::class)
class SavedFeedControllerTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var savedFeedService: SavedFeedService

    @Test
    fun responseIsNeverStored() {
        given(savedFeedService.feed(listOf("octocat/hello"))).willReturn(SavedFeedResponse(null, emptyList()))

        mockMvc.post("/saved") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"repos":["octocat/hello"]}"""
        }.andExpect {
            status { isOk() }
            header { string("Cache-Control", "no-store") }
        }
    }

    @Test
    fun invalidNamesAndDuplicatesAreDropped() {
        given(savedFeedService.feed(listOf("octocat/hello"))).willReturn(SavedFeedResponse(null, emptyList()))

        mockMvc.post("/saved") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"repos":["octocat/hello","OCTOCAT/hello","no-slash","octo/..",""]}"""
        }.andExpect {
            status { isOk() }
        }
        verify(savedFeedService).feed(listOf("octocat/hello"))
    }

    @Test
    fun tooManyReposAreRejected() {
        val repos = (1..SavedFeedService.MAX_REPOS + 1).joinToString(",") { "\"octocat/repo-$it\"" }

        mockMvc.post("/saved") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"repos":[$repos]}"""
        }.andExpect {
            status { isBadRequest() }
        }
        verify(savedFeedService, never()).feed(anyList())
    }
}
