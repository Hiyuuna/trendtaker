package io.github.hiyuuna.trendtaker.ai

import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeeklyPromptTest {

    private val mapper = JsonMapper.builder().build()
    private val alpha = WeeklyRepoSignal(
        repo = "octocat/alpha", weeklyRank = 1, starsGainedWeek = 12345, stars = 20000,
        description = "A fast agent tool", language = "Rust", topics = listOf("agent", "cli"), ageDays = 12,
        dailyGains = listOf(DailyGain(LocalDate.parse("2099-03-10"), 400), DailyGain(LocalDate.parse("2099-03-11"), 9000)),
        releaseTag = "v2.0", releaseDaysAgo = 1, readmeHead = "Alpha runs agents in a terminal.",
        dailySummaries = listOf(EarlierSummary(1, "어제 v2.0 릴리스가 나왔습니다.")),
    )
    private val icu = WeeklyRepoSignal("996icu/996.ICU", 2, 800, 270000, "Work schedule list", null, emptyList(), 2800)
    private val gamma = WeeklyRepoSignal("octocat/gamma", 3, 650, 3100, "Notes app", "Go", listOf("notes"), 400)
    private val signals = WeeklySignals(
        repos = listOf(alpha, icu, gamma),
        topics = listOf(WeeklyTopicSignal("agent", 14, 9, 2), WeeklyTopicSignal("cli", 6, null, null)),
    )

    private val alphaBody = "octocat/alpha는 터미널에서 에이전트를 돌리는 도구입니다. 이번 주에 별이 12,345개 늘었고, 하루 전 v2.0 릴리스가 나온 날 9000개가 몰렸습니다."
    private val icuBody = "996icu/996.ICU는 근무 시간표를 모은 목록입니다. 이번 주에 별이 800개 늘었고, 이유로 볼 만한 릴리스나 변화는 보이지 않습니다."
    private val gammaBody = "octocat/gamma는 Go로 만든 노트 앱입니다. 이번 주에 별이 650개 늘어 주간 3위에 올랐습니다."
    private val intro = "이번 주에는 agent 분야 리포가 상위권에 여럿 올랐습니다."

    private fun item(repo: String, body: String, signals: String = "\"description\",\"stars_gained_week\"", en: String? = null): String {
        val english = en?.let { ",\"body_en\":\"$it\"" } ?: ""
        return "{\"repo\":\"$repo\",\"body\":\"$body\"$english,\"signals\":[$signals]}"
    }

    private fun answer(vararg items: String, intro: String? = this.intro): String {
        val head = intro?.let { "\"intro\":\"$it\"," } ?: ""
        return "{$head\"items\":[${items.joinToString(",")}]}"
    }

    private fun full() = answer(item("octocat/alpha", alphaBody), item("996icu/996.ICU", icuBody), item("octocat/gamma", gammaBody))

    @Test
    fun validReportIsKeptInRankOrder() {
        // AI가 순서를 바꿔 적어도 순위 순서로 되돌린다.
        val shuffled = answer(item("octocat/gamma", gammaBody), item("octocat/alpha", alphaBody), item("996icu/996.ICU", icuBody))

        val report = WeeklyPrompt.parse(shuffled, signals, mapper)

        assertNotNull(report)
        assertEquals(listOf("octocat/alpha", "996icu/996.ICU", "octocat/gamma"), report.items.map { it.repo })
        assertEquals(intro, report.intro)
        assertEquals(listOf("description", "stars_gained_week"), report.items[0].signals)
    }

    @Test
    fun codeFenceAroundJsonIsIgnored() {
        assertNotNull(WeeklyPrompt.parse("```json\n${full()}\n```", signals, mapper))
    }

    @Test
    fun repoThatWasNotSentIsDropped() {
        // 보낸 적 없는 리포의 단락은 버린다. 남은 단락이 셋이면 리포트는 낸다.
        val report = WeeklyPrompt.parse(
            answer(item("octocat/alpha", alphaBody), item("996icu/996.ICU", icuBody), item("octocat/gamma", gammaBody), item("someone/else", gammaBody)),
            signals, mapper,
        )

        assertNotNull(report)
        assertEquals(3, report.items.size)
    }

    @Test
    fun reportWithTooFewValidItemsIsDropped() {
        // gamma 단락의 999는 gamma에 보낸 값에 없다. 통과한 단락이 둘뿐이라 리포트를 내지 않는다.
        val made = gammaBody.replace("650", "999")

        assertNull(WeeklyPrompt.parse(answer(item("octocat/alpha", alphaBody), item("996icu/996.ICU", icuBody), item("octocat/gamma", made)), signals, mapper))
    }

    @Test
    fun numberFromAnotherRepoIsDropped() {
        // 800은 996.ICU의 숫자다. gamma 단락에 쓰면 gamma에 보낸 값에 없어서 버린다.
        val borrowed = gammaBody.replace("650", "800")

        assertNull(WeeklyPrompt.parse(answer(item("octocat/alpha", alphaBody), item("996icu/996.ICU", icuBody), item("octocat/gamma", borrowed)), signals, mapper))
    }

    @Test
    fun numberInsideRepoNameAndSmallNumbersPass() {
        // 996은 리포 이름에 든 숫자라 그 리포의 JSON에 있고, "3위" 같은 작은 수는 검사하지 않는다.
        val report = WeeklyPrompt.parse(full(), signals, mapper)

        assertNotNull(report)
        assertTrue(report.items[1].body.contains("996icu/996.ICU"))
    }

    @Test
    fun itemWithoutAnAllowedSignalIsDropped() {
        // 허용하지 않은 근거 이름(news)만 댄 단락은 버린다.
        val report = WeeklyPrompt.parse(
            answer(item("octocat/alpha", alphaBody), item("996icu/996.ICU", icuBody), item("octocat/gamma", gammaBody, "\"news\"")),
            signals, mapper,
        )

        assertNull(report)
    }

    @Test
    fun repeatedRepoIsCountedOnce() {
        assertNull(WeeklyPrompt.parse(answer(item("octocat/alpha", alphaBody), item("octocat/alpha", alphaBody), item("octocat/gamma", gammaBody)), signals, mapper))
    }

    @Test
    fun badIntroIsLeftOutButItemsAreKept() {
        // intro에 보낸 적 없는 숫자(13,145)가 있으면 intro만 비우고 단락은 살린다.
        val report = WeeklyPrompt.parse(
            answer(item("octocat/alpha", alphaBody), item("996icu/996.ICU", icuBody), item("octocat/gamma", gammaBody), intro = "이번 주 상위 리포는 별이 모두 13,145개 늘었습니다."),
            signals, mapper,
        )

        assertNotNull(report)
        assertNull(report.intro)
        assertEquals(3, report.items.size)
    }

    @Test
    fun brokenEnglishIsDroppedButKoreanIsKept() {
        val report = WeeklyPrompt.parse(
            answer(
                item("octocat/alpha", alphaBody, en = "octocat/alpha runs agents in a terminal. It gained 99,999 stars this week."),
                item("996icu/996.ICU", icuBody, en = "996icu/996.ICU is a list of work schedules. It gained 800 stars this week."),
                item("octocat/gamma", gammaBody),
            ),
            signals, mapper,
        )

        assertNotNull(report)
        assertNull(report.items[0].bodyEn)
        assertNotNull(report.items[1].bodyEn)
        assertNull(report.items[2].bodyEn)
    }

    @Test
    fun peakDayIsSentOnlyWhenThereAreDaysToCompare() {
        val payload = WeeklyPrompt.user(signals, mapper)

        // alpha는 이틀 치가 있어 몰린 날을 보내고, 하루 치도 없는 리포는 보내지 않는다.
        assertTrue(payload.contains("\"peak_day\":\"2099-03-11\""))
        assertTrue(payload.contains("\"peak_day_stars_gained\":9000"))
        assertEquals(1, Regex("\"peak_day\"").findAll(payload).count())
        // 지난주 값이 없는 토픽은 지난주 키를 아예 보내지 않는다.
        assertEquals(1, Regex("repos_last_week").findAll(payload).count())
    }

    @Test
    fun answerThatIsNotJsonIsDropped() {
        assertNull(WeeklyPrompt.parse("이번 주는 답할 수 없습니다", signals, mapper))
    }
}
