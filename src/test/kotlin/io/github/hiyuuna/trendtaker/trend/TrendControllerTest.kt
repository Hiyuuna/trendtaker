package io.github.hiyuuna.trendtaker.trend

import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.LocalDate

@WebMvcTest(TrendController::class)
class TrendControllerTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var trendService: TrendService

    @MockitoBean
    lateinit var risingService: RisingService

    @MockitoBean
    lateinit var topicGroupService: TopicGroupService

    @MockitoBean
    lateinit var languageTrendService: LanguageTrendService

    @MockitoBean
    lateinit var ownerRankService: OwnerRankService

    @MockitoBean
    lateinit var streakService: StreakService

    private val response = TrendResponse(
        period = "day",
        from = LocalDate.parse("2026-11-28"),
        to = LocalDate.parse("2026-11-29"),
        items = listOf(TrendItem(1, "octocat/hello", "https://github.com/octocat/hello", 1840, 312)),
    )

    @Test
    fun trendingReturnsRankedItems() {
        given(trendService.trending(20, null, TrendPeriod.DAY)).willReturn(response)

        mockMvc.get("/trending").andExpect {
            status { isOk() }
            jsonPath("$.period") { value("day") }
            jsonPath("$.from") { value("2026-11-28") }
            jsonPath("$.to") { value("2026-11-29") }
            jsonPath("$.items[0].rank") { value(1) }
            jsonPath("$.items[0].fullName") { value("octocat/hello") }
            jsonPath("$.items[0].gained") { value(312) }
        }
    }

    @Test
    fun successfulResponseCanBeCachedBriefly() {
        given(trendService.trending(20, null, TrendPeriod.DAY)).willReturn(response)

        mockMvc.get("/trending").andExpect {
            status { isOk() }
            header { string("Cache-Control", "max-age=300, public") }
        }
    }

    @Test
    fun unchangedResponseIsAnsweredWith304() {
        given(trendService.trending(20, null, TrendPeriod.DAY)).willReturn(response)

        val etag = mockMvc.get("/trending").andExpect {
            status { isOk() }
            header { exists("ETag") }
        }.andReturn().response.getHeader("ETag")!!

        mockMvc.get("/trending") { header("If-None-Match", etag) }.andExpect {
            status { isNotModified() }
        }
    }

    @Test
    fun errorResponseIsNotMarkedCacheable() {
        mockMvc.get("/trending?period=year").andExpect {
            status { isBadRequest() }
            header { doesNotExist("Cache-Control") }
        }
    }

    @Test
    fun limitParameterIsPassedToService() {
        given(trendService.trending(5, null, TrendPeriod.DAY)).willReturn(response)

        mockMvc.get("/trending?limit=5").andExpect {
            status { isOk() }
            jsonPath("$.items[0].stars") { value(1840) }
        }
    }

    @Test
    fun dateParameterIsPassedToService() {
        given(trendService.trending(20, LocalDate.parse("2026-11-29"), TrendPeriod.DAY)).willReturn(response)

        mockMvc.get("/trending?date=2026-11-29").andExpect {
            status { isOk() }
            jsonPath("$.to") { value("2026-11-29") }
        }
    }

    @Test
    fun limitAboveMaxIsCappedBeforeCachedCall() {
        given(trendService.trending(TrendService.MAX_LIMIT, null, TrendPeriod.DAY)).willReturn(response)

        mockMvc.get("/trending?limit=100000").andExpect {
            status { isOk() }
            jsonPath("$.items[0].rank") { value(1) }
        }
    }

    @Test
    fun futureDateIsTreatedAsLatest() {
        given(trendService.trending(20, null, TrendPeriod.DAY)).willReturn(response)

        mockMvc.get("/trending?date=2999-01-01").andExpect {
            status { isOk() }
            jsonPath("$.to") { value("2026-11-29") }
        }
    }

    @Test
    fun invalidDateReturnsBadRequest() {
        mockMvc.get("/trending?date=2026-13-40").andExpect {
            status { isBadRequest() }
        }
    }

    @Test
    fun periodParameterIsPassedToService() {
        given(trendService.trending(20, null, TrendPeriod.WEEK)).willReturn(response.copy(period = "week"))

        mockMvc.get("/trending?period=WEEK").andExpect {
            status { isOk() }
            jsonPath("$.period") { value("week") }
        }
    }

    @Test
    fun invalidPeriodReturnsBadRequest() {
        mockMvc.get("/trending?period=year").andExpect {
            status { isBadRequest() }
        }
    }

    @Test
    fun sortParameterIsPassedToService() {
        given(trendService.trending(20, null, TrendPeriod.DAY, TrendSort.FORKS)).willReturn(response.copy(sort = "forks"))

        mockMvc.get("/trending?sort=FORKS").andExpect {
            status { isOk() }
            jsonPath("$.sort") { value("forks") }
        }
    }

    @Test
    fun languageParameterIsPassedToService() {
        given(trendService.trending(20, null, TrendPeriod.DAY, TrendSort.GAINED, "Kotlin"))
            .willReturn(response.copy(language = "Kotlin"))

        mockMvc.get("/trending?language=Kotlin").andExpect {
            status { isOk() }
            jsonPath("$.language") { value("Kotlin") }
        }
    }

    @Test
    fun newParameterIsPassedToService() {
        given(trendService.trending(20, null, TrendPeriod.DAY, TrendSort.GAINED, null, true))
            .willReturn(response.copy(items = emptyList()))

        mockMvc.get("/trending?new=true").andExpect {
            status { isOk() }
            jsonPath("$.items") { isEmpty() }
        }
    }

    @Test
    fun tooLongLanguageReturnsBadRequest() {
        mockMvc.get("/trending?language=${"a".repeat(51)}").andExpect {
            status { isBadRequest() }
        }
    }

    @Test
    fun languagesReturnsCounts() {
        given(trendService.languages(TrendController.MAX_LANGUAGES)).willReturn(listOf(LanguageCount("Python", 2)))

        mockMvc.get("/trending/languages").andExpect {
            status { isOk() }
            jsonPath("$[0].language") { value("Python") }
            jsonPath("$[0].count") { value(2) }
        }
    }

    @Test
    fun languagesAreCutFromOneSharedResult() {
        given(trendService.languages(TrendController.MAX_LANGUAGES))
            .willReturn(listOf(LanguageCount("Python", 3), LanguageCount("Go", 2), LanguageCount("Rust", 1)))

        mockMvc.get("/trending/languages?limit=2").andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(2) }
            jsonPath("$[1].language") { value("Go") }
        }
    }

    @Test
    fun invalidSortReturnsBadRequest() {
        mockMvc.get("/trending?sort=score").andExpect {
            status { isBadRequest() }
        }
    }

    @Test
    fun risingReturnsItems() {
        given(risingService.rising(TrendService.MAX_LIMIT)).willReturn(
            RisingResponse(
                from = LocalDate.parse("2026-11-28"),
                to = LocalDate.parse("2026-11-29"),
                items = listOf(RisingItem(1, "octocat/hello", "https://github.com/octocat/hello", 900, 300, 12.5, 24.0)),
            ),
        )

        mockMvc.get("/trending/rising").andExpect {
            status { isOk() }
            jsonPath("$.items[0].fullName") { value("octocat/hello") }
            jsonPath("$.items[0].usualDaily") { value(12.5) }
            jsonPath("$.items[0].ratio") { value(24.0) }
        }
    }

    @Test
    fun risingIsCutFromOneSharedResult() {
        val items = (1..3).map { RisingItem(it, "octocat/rising-$it", "https://github.com/octocat/rising-$it", 900, 300, 12.5, 24.0) }
        given(risingService.rising(TrendService.MAX_LIMIT)).willReturn(
            RisingResponse(from = LocalDate.parse("2026-11-28"), to = LocalDate.parse("2026-11-29"), items = items),
        )

        mockMvc.get("/trending/rising?limit=2").andExpect {
            status { isOk() }
            jsonPath("$.items.length()") { value(2) }
            jsonPath("$.items[1].fullName") { value("octocat/rising-2") }
        }
    }

    @Test
    fun risingLimitIsCappedBeforeCachedCall() {
        given(risingService.rising(TrendService.MAX_LIMIT)).willReturn(
            RisingResponse(from = LocalDate.parse("2026-11-28"), to = LocalDate.parse("2026-11-29"), items = emptyList()),
        )

        mockMvc.get("/trending/rising?limit=5000").andExpect {
            status { isOk() }
            jsonPath("$.to") { value("2026-11-29") }
        }
    }

    @Test
    fun topicsReturnsGroups() {
        given(topicGroupService.weekly()).willReturn(
            TopicGroupResponse(
                from = LocalDate.parse("2026-11-22"),
                to = LocalDate.parse("2026-11-29"),
                groups = listOf(
                    TopicGroup(
                        name = "mcp",
                        topics = listOf("mcp", "llm"),
                        repos = listOf(TopicGroupRepo(3, "octocat/hello", "https://github.com/octocat/hello")),
                    ),
                ),
                keywords = listOf(TopicKeyword(1, "mcp", repos = 5, previousRepos = 3, previousRank = 2)),
            ),
        )

        mockMvc.get("/trending/topics").andExpect {
            status { isOk() }
            jsonPath("$.keywords[0].name") { value("mcp") }
            jsonPath("$.keywords[0].previousRank") { value(2) }
            jsonPath("$.groups[0].name") { value("mcp") }
            jsonPath("$.groups[0].topics[1]") { value("llm") }
            jsonPath("$.groups[0].repos[0].rank") { value(3) }
        }
    }

    @Test
    fun ownersReturnsHotAndRisingWithAndWithoutOrganizations() {
        val org = OwnerRank(1, "bigcorp", "https://github.com/bigcorp", true, 3, 90000, 1200, "bigcorp/app")
        val person = OwnerRank(1, "octocat", "https://github.com/octocat", false, 1, 5000, 800, "octocat/hello")
        given(ownerRankService.weekly()).willReturn(
            OwnerRankResponse(
                from = LocalDate.parse("2026-12-03"),
                to = LocalDate.parse("2026-12-10"),
                hot = listOf(org),
                rising = listOf(org),
                hotPeople = listOf(person),
                risingPeople = listOf(person),
            ),
        )

        mockMvc.get("/trending/owners").andExpect {
            status { isOk() }
            jsonPath("$.hot[0].login") { value("bigcorp") }
            jsonPath("$.hot[0].organization") { value(true) }
            jsonPath("$.hotPeople[0].login") { value("octocat") }
            jsonPath("$.risingPeople[0].gained") { value(800) }
        }
    }

    @Test
    fun languageTrendReturnsWeeklyCounts() {
        given(languageTrendService.weekly()).willReturn(
            LanguageTrendResponse(
                from = LocalDate.parse("2026-12-01"),
                to = LocalDate.parse("2026-12-08"),
                previousFrom = LocalDate.parse("2026-11-24"),
                previousTo = LocalDate.parse("2026-12-01"),
                languages = listOf(LanguageTrend("Python", 23, 19), LanguageTrend("Rust", 9, null)),
            ),
        )

        mockMvc.get("/trending/languages/weekly").andExpect {
            status { isOk() }
            jsonPath("$.languages[0].language") { value("Python") }
            jsonPath("$.languages[0].previousCount") { value(19) }
            jsonPath("$.languages[1].previousCount") { doesNotExist() }
        }
    }
}
