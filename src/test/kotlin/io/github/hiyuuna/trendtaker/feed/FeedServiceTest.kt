package io.github.hiyuuna.trendtaker.feed

import io.github.hiyuuna.trendtaker.trend.TrendItem
import io.github.hiyuuna.trendtaker.trend.TrendPeriod
import io.github.hiyuuna.trendtaker.trend.TrendResponse
import io.github.hiyuuna.trendtaker.trend.TrendService
import io.github.hiyuuna.trendtaker.trend.TrendSort
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.w3c.dom.Document
import java.time.LocalDate
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FeedServiceTest {

    private val trendService = mock(TrendService::class.java)
    private val feedService = FeedService(trendService, "https://trendtaker.dev/")

    private fun day(value: String) = LocalDate.parse(value)

    private fun week(from: String?, to: String?, vararg items: TrendItem) =
        TrendResponse("week", from?.let(::day), to?.let(::day), items.toList())

    private val item = TrendItem(1, "octocat/<hello>", "https://github.com/octocat/hello?a=1&b=2", 1200, 300)

    private fun parse(xml: String): Document =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(xml.byteInputStream())

    private fun texts(document: Document, tag: String) =
        document.getElementsByTagName(tag).let { nodes -> (0 until nodes.length).map { nodes.item(it).textContent } }

    @Test
    fun feedListsRecentWeeksNewestFirst() {
        given(trendService.trending(10, null, TrendPeriod.WEEK, TrendSort.GAINED, null))
            .willReturn(week("2026-11-29", "2026-12-06", item))
        given(trendService.trending(10, day("2026-11-29"), TrendPeriod.WEEK, TrendSort.GAINED, null))
            .willReturn(week("2026-11-22", "2026-11-29", item))
        given(trendService.trending(10, day("2026-11-22"), TrendPeriod.WEEK, TrendSort.GAINED, null))
            .willReturn(week(null, "2026-11-22"))

        val document = parse(feedService.weekly())

        assertEquals("http://www.w3.org/2005/Atom", document.documentElement.namespaceURI)
        assertEquals(
            listOf("trendtaker weekly", "Weekly trending 2026-11-29 to 2026-12-06", "Weekly trending 2026-11-22 to 2026-11-29"),
            texts(document, "title"),
        )
        assertEquals("2026-12-06T00:00:00Z", texts(document, "updated").first())
    }

    @Test
    fun entryIdStaysTheSameWithinAWeek() {
        // 구간은 날마다 하루씩 밀리지만, 같은 주 안에서는 글 id가 같아야 구독 프로그램이 새 글로 보지 않는다.
        fun entryIds(from: String, to: String): List<String> {
            given(trendService.trending(10, null, TrendPeriod.WEEK, TrendSort.GAINED, null)).willReturn(week(from, to, item))
            given(trendService.trending(10, day(from), TrendPeriod.WEEK, TrendSort.GAINED, null)).willReturn(week(null, from))
            return texts(parse(feedService.weekly()), "id").drop(1)
        }

        // 2026-12-07은 월요일이다. 월요일과 수요일은 같은 주, 다음 월요일은 다른 주.
        val monday = entryIds("2026-11-30", "2026-12-07")
        val wednesday = entryIds("2026-12-02", "2026-12-09")
        val nextMonday = entryIds("2026-12-07", "2026-12-14")

        assertEquals(listOf("https://trendtaker.dev/feed.xml:week-2026-12-07"), monday)
        assertEquals(monday, wednesday)
        assertEquals(listOf("https://trendtaker.dev/feed.xml:week-2026-12-14"), nextMonday)
    }

    @Test
    fun entryContentIsEscapedHtml() {
        given(trendService.trending(10, null, TrendPeriod.WEEK, TrendSort.GAINED, null))
            .willReturn(week("2026-11-29", "2026-12-06", item))
        given(trendService.trending(10, day("2026-11-29"), TrendPeriod.WEEK, TrendSort.GAINED, null))
            .willReturn(week(null, "2026-11-29"))

        val content = texts(parse(feedService.weekly()), "content").single()

        assertTrue(content.contains("<a href=\"https://github.com/octocat/hello?a=1&amp;b=2\">octocat/&lt;hello&gt;</a>"))
        assertTrue(content.contains("+300 stars (1,200 total)"))
    }

    @Test
    fun languageIsPassedAndShownInFeed() {
        given(trendService.trending(10, null, TrendPeriod.WEEK, TrendSort.GAINED, "C++"))
            .willReturn(week(null, "2026-12-06"))

        val document = parse(feedService.weekly("C++"))

        assertEquals("trendtaker weekly - C++", texts(document, "title").single())
        assertEquals("https://trendtaker.dev/feed.xml?language=C%2B%2B", texts(document, "id").single())
    }

    @Test
    fun weeksWithoutItemsAreSkipped() {
        given(trendService.trending(10, null, TrendPeriod.WEEK, TrendSort.GAINED, null))
            .willReturn(week("2026-11-29", "2026-12-06"))
        given(trendService.trending(10, day("2026-11-29"), TrendPeriod.WEEK, TrendSort.GAINED, null))
            .willReturn(week("2026-11-22", "2026-11-29", item))
        given(trendService.trending(10, day("2026-11-22"), TrendPeriod.WEEK, TrendSort.GAINED, null))
            .willReturn(week(null, "2026-11-22"))

        val document = parse(feedService.weekly())

        assertEquals(1, document.getElementsByTagName("entry").length)
    }

    @Test
    fun topicFeedKeepsOnlyReposWithThatTopic() {
        val llm = TrendItem(1, "octocat/llm-tool", "https://github.com/octocat/llm-tool", 1200, 300, topics = listOf("llm"))
        val other = TrendItem(2, "octocat/game", "https://github.com/octocat/game", 900, 200, topics = listOf("game"))
        given(trendService.trending(100, null, TrendPeriod.WEEK, TrendSort.GAINED, null))
            .willReturn(week("2026-11-29", "2026-12-06", llm, other))
        given(trendService.trending(100, day("2026-11-29"), TrendPeriod.WEEK, TrendSort.GAINED, null))
            .willReturn(week(null, "2026-11-29"))

        val document = parse(feedService.weekly(topic = "llm"))
        val content = texts(document, "content").single()

        assertEquals("trendtaker weekly - #llm", texts(document, "title").first())
        assertTrue(content.contains("octocat/llm-tool"))
        assertTrue(!content.contains("octocat/game"))
    }
}
