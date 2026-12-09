package io.github.hiyuuna.trendtaker.search

import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@WebMvcTest(SearchController::class)
class SearchControllerTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var searchService: SearchService

    private val item = SearchItem(1, "a/vector-db", "https://github.com/a/vector-db", "vector database", "Rust", 500, 120, 3.2f)

    @Test
    fun searchReturnsRankedItems() {
        given(searchService.search("vector", 20, null)).willReturn(SearchResponse("vector", listOf(item)))

        mockMvc.get("/search?q=vector").andExpect {
            status { isOk() }
            jsonPath("$.query") { value("vector") }
            jsonPath("$.items[0].fullName") { value("a/vector-db") }
            jsonPath("$.items[0].gained") { value(120) }
        }
    }

    @Test
    fun languageAndLimitArePassed() {
        given(searchService.search("cli", 5, "Go")).willReturn(SearchResponse("cli", emptyList()))

        mockMvc.get("/search?q=cli&limit=5&language=Go").andExpect {
            status { isOk() }
            jsonPath("$.items") { isEmpty() }
        }
    }

    @Test
    fun blankQueryReturnsBadRequest() {
        mockMvc.get("/search") { param("q", " ") }.andExpect {
            status { isBadRequest() }
        }
    }

    @Test
    fun tooLongQueryReturnsBadRequest() {
        mockMvc.get("/search") { param("q", "a ".repeat(51)) }.andExpect {
            status { isBadRequest() }
        }
    }

    @Test
    fun tooLongLanguageReturnsBadRequest() {
        mockMvc.get("/search") {
            param("q", "cli")
            param("language", "a".repeat(51))
        }.andExpect {
            status { isBadRequest() }
        }
    }

    @Test
    fun missingQueryReturnsBadRequest() {
        mockMvc.get("/search").andExpect {
            status { isBadRequest() }
        }
    }

    @Test
    fun trendFalseIsPassed() {
        given(searchService.search("vector", 20, null, false)).willReturn(SearchResponse("vector", listOf(item), trend = false))

        mockMvc.get("/search?q=vector&trend=false").andExpect {
            status { isOk() }
            jsonPath("$.trend") { value(false) }
        }
    }

    @Test
    fun suggestReturnsCompletions() {
        given(searchService.suggest("rea", 8)).willReturn(listOf("facebook/react"))

        mockMvc.get("/search/suggest?prefix=rea").andExpect {
            status { isOk() }
            jsonPath("$[0]") { value("facebook/react") }
        }
    }

    @Test
    fun blankSuggestPrefixReturnsEmptyList() {
        mockMvc.get("/search/suggest") { param("prefix", "  ") }.andExpect {
            status { isOk() }
            jsonPath("$") { isEmpty() }
        }
    }
}
