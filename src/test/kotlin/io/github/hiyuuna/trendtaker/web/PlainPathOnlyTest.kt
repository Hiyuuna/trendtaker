package io.github.hiyuuna.trendtaker.web

import io.github.hiyuuna.trendtaker.search.SearchController
import io.github.hiyuuna.trendtaker.search.SearchService
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@WebMvcTest(SearchController::class)
class PlainPathOnlyTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var searchService: SearchService

    @Test
    fun pathWithSemicolonIsRejected() {
        mockMvc.get("/search/suggest;a=1?prefix=kotlin").andExpect { status { isBadRequest() } }
    }

    @Test
    fun semicolonInTheQueryIsFine() {
        mockMvc.get("/search/suggest?prefix=a;b").andExpect { status { isOk() } }
    }
}
