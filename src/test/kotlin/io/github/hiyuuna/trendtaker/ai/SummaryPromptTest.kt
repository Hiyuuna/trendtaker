package io.github.hiyuuna.trendtaker.ai

import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SummaryPromptTest {

    private val mapper = JsonMapper.builder().build()
    private val expected = setOf("octocat/alpha", "octocat/beta")

    @Test
    fun validLinesAreKept() {
        val answer = """
            [{"repo":"octocat/alpha","summary":"어제 v2.0 릴리스가 나왔습니다. 평소보다 12배 많은 별이 늘었습니다.","signals":["latest_release","ratio_vs_usual"]}]
        """.trimIndent()

        val lines = SummaryPrompt.parse(answer, expected, mapper)

        assertEquals(1, lines.size)
        assertEquals("octocat/alpha", lines[0].repo)
        assertEquals(listOf("latest_release", "ratio_vs_usual"), lines[0].signals)
    }

    @Test
    fun codeFenceAroundJsonIsIgnored() {
        val answer = "```json\n[{\"repo\":\"octocat/beta\",\"summary\":\"하루에 별이 300개 늘었습니다. 만든 지 5일 된 리포입니다.\",\"signals\":[\"stars_gained_today\",\"age_days\"]}]\n```"

        assertEquals(1, SummaryPrompt.parse(answer, expected, mapper).size)
    }

    @Test
    fun repoThatWasNotAskedIsDropped() {
        // 요청하지 않은 리포를 지어내면 버린다.
        val answer = """[{"repo":"someone/else","summary":"어제 릴리스가 나와 별이 많이 늘었습니다.","signals":["latest_release"]}]"""

        assertTrue(SummaryPrompt.parse(answer, expected, mapper).isEmpty())
    }

    @Test
    fun summaryWithoutKoreanIsDropped() {
        val answer = """[{"repo":"octocat/alpha","summary":"It gained many stars after a release.","signals":["latest_release"]}]"""

        assertTrue(SummaryPrompt.parse(answer, expected, mapper).isEmpty())
    }

    @Test
    fun unknownSignalNamesAreRemovedAndLineWithoutSignalsIsDropped() {
        // 해커뉴스처럼 우리가 보내지 않은 근거를 대면 그 이름은 빼고, 남는 근거가 없으면 문장도 버린다.
        val answer = """
            [{"repo":"octocat/alpha","summary":"해커뉴스 1위에 올라 별이 많이 늘었습니다.","signals":["hacker_news"]},
             {"repo":"octocat/beta","summary":"하루에 별이 300개 늘었습니다. 해커뉴스에도 올랐습니다.","signals":["stars_gained_today","hacker_news"]}]
        """.trimIndent()

        val lines = SummaryPrompt.parse(answer, expected, mapper)

        assertEquals(listOf("octocat/beta"), lines.map { it.repo })
        assertEquals(listOf("stars_gained_today"), lines[0].signals)
    }

    @Test
    fun agreedSentenceForMissingReasonIsKeptWithoutSignals() {
        val answer = """[{"repo":"octocat/alpha","summary":"${SummaryPrompt.NO_CLEAR_REASON}","signals":[]}]"""

        assertEquals(1, SummaryPrompt.parse(answer, expected, mapper).size)
    }

    @Test
    fun brokenAnswerGivesNothing() {
        assertTrue(SummaryPrompt.parse("오늘은 답할 수 없습니다", expected, mapper).isEmpty())
        assertTrue(SummaryPrompt.parse("[{\"repo\":", expected, mapper).isEmpty())
    }

    @Test
    fun duplicateRepoKeepsFirstLine() {
        val line = """{"repo":"octocat/alpha","summary":"하루에 별이 300개 늘었습니다.","signals":["stars_gained_today"]}"""

        assertEquals(1, SummaryPrompt.parse("[$line,$line]", expected, mapper).size)
    }

    @Test
    fun readmeKeepsTextOnly() {
        val raw = "<p align=\"center\"><img src=\"logo.png\"></p>\n\n# Alpha\n\n![badge](https://x/y.svg)\nA [fast](https://example.com) tool.\n<!-- hidden -->"

        assertEquals("# Alpha\nA fast tool.", RepoSignals.cleanReadme(raw, 1000))
        assertNull(RepoSignals.cleanReadme("   ", 1000))
    }

    @Test
    fun ratioUsesUsualFloor() {
        // 평소 하루 0개였어도 3개로 본다. 80 / 3 = 26.7
        assertEquals(26.7, RepoSignals.ratio(80, 0.0))
        assertEquals(5.0, RepoSignals.ratio(300, 60.0))
    }

    @Test
    fun unknownValuesAreNotSentToTheModel() {
        val signals = RepoSignals(
            repo = "octocat/alpha", description = null, language = null, topics = emptyList(), owner = "octocat",
            ownerType = null, ageDays = 3, stars = 500, starsGained = 120, usualDaily = null, ratio = null,
            forksGained = null, issuesGained = null, watchersGained = null, dailyRank = 1, picked = false,
            releaseTag = null, releaseDaysAgo = null, readmeHead = null,
        )

        // 모르는 값을 0으로 보내면 "포크가 늘지 않았다"고 지어낼 수 있어서 키 자체를 뺀다.
        assertEquals(setOf("repo", "owner", "age_days", "stars", "stars_gained_today", "daily_rank"), signals.toPromptMap().keys)
    }

    @Test
    fun englishSummaryIsKeptWhenValid() {
        val answer = """[{"repo":"octocat/alpha","summary":"하루에 별이 300개 늘었습니다.","summary_en":"It gained 300 stars in a day.","signals":["stars_gained_today"]}]"""

        assertEquals("It gained 300 stars in a day.", SummaryPrompt.parse(answer, expected, mapper)[0].summaryEn)
    }

    @Test
    fun englishWithKoreanOrMissingIsDroppedButKoreanStays() {
        val mixed = """[{"repo":"octocat/alpha","summary":"하루에 별이 300개 늘었습니다.","summary_en":"별이 300 stars 늘었습니다.","signals":["stars_gained_today"]}]"""
        val missing = """[{"repo":"octocat/alpha","summary":"하루에 별이 300개 늘었습니다.","signals":["stars_gained_today"]}]"""

        assertEquals(null, SummaryPrompt.parse(mixed, expected, mapper)[0].summaryEn)
        assertEquals(null, SummaryPrompt.parse(missing, expected, mapper)[0].summaryEn)
    }

    @Test
    fun agreedSentenceGetsAgreedEnglish() {
        val answer = """[{"repo":"octocat/alpha","summary":"${SummaryPrompt.NO_CLEAR_REASON}","signals":[]}]"""

        assertEquals(SummaryPrompt.NO_CLEAR_REASON_EN, SummaryPrompt.parse(answer, expected, mapper)[0].summaryEn)
    }

    @Test
    fun agreedSentenceIsDroppedWhenRepoCanBeDescribed() {
        // 설명이나 README가 있는 리포인데 "이유 없음"으로 답하면, 쓸 글이 있는데 건너뛴 답이라 버린다.
        val answer = """[{"repo":"octocat/alpha","summary":"${SummaryPrompt.NO_CLEAR_REASON}","signals":[]},
            {"repo":"octocat/beta","summary":"${SummaryPrompt.NO_CLEAR_REASON}","signals":[]}]"""

        val lines = SummaryPrompt.parse(answer, expected, mapper, describable = setOf("octocat/alpha"))

        assertEquals(listOf("octocat/beta"), lines.map { it.repo })
    }

    @Test
    fun previousSummaryCountsAsEvidence() {
        val answer = """[{"repo":"octocat/alpha","summary":"어제는 v2.0 릴리스로 주목받았습니다. 오늘도 별이 300개 늘었습니다.","signals":["previous_summary","stars_gained_today","top_streak_days"]}]"""

        assertEquals(listOf("previous_summary", "stars_gained_today", "top_streak_days"), SummaryPrompt.parse(answer, expected, mapper)[0].signals)
    }

    @Test
    fun previousSummaryIsSentOnlyWithItsAge() {
        val base = RepoSignals(
            repo = "octocat/alpha", description = "A fast tool", language = null, topics = emptyList(), owner = "octocat",
            ownerType = null, ageDays = 3, stars = 500, starsGained = 120, usualDaily = null, ratio = null,
            forksGained = null, issuesGained = null, watchersGained = null, dailyRank = 1, picked = false,
            releaseTag = null, releaseDaysAgo = null, readmeHead = null,
        )
        val withPrevious = base.copy(previousSummary = "어제 v2.0 릴리스가 나왔습니다.", previousSummaryDaysAgo = 1, starsGainedPreviousDay = 800, topStreakDays = 6)

        // 며칠 전 판단인지 모르면 지난 일을 오늘 일처럼 쓸 수 있어서, 날짜가 없으면 요약도 보내지 않는다.
        assertTrue("previous_summary" !in base.copy(previousSummary = "어제 v2.0 릴리스가 나왔습니다.").toPromptMap())
        assertEquals(1L, withPrevious.toPromptMap()["previous_summary_days_ago"])
        assertEquals(800, withPrevious.toPromptMap()["stars_gained_previous_day"])
        assertEquals(6, withPrevious.toPromptMap()["top_streak_days"])
        assertTrue(base.describable)
        assertTrue(!base.copy(description = null).describable)
    }
}
