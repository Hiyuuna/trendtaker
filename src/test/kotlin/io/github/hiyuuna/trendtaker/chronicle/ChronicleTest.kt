package io.github.hiyuuna.trendtaker.chronicle

import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChronicleTest {

    private val month = YearMonth.parse("2099-03")

    private fun row(
        day: String,
        rank: Int,
        repoId: Long,
        gained: Int = 10,
        name: String = "octo/repo-$repoId",
        language: String? = null,
        topics: List<String> = emptyList(),
        firstSeen: String? = "2099-01-01",
    ) = ChronicleRow(LocalDate.parse(day), rank, repoId, name, 1000, gained, language, topics, firstSeen?.let(LocalDate::parse))

    @Test
    fun championsAreListedByDayAndCountedPerRepo() {
        val chapter = Chronicle.chapter(
            month,
            listOf(
                row("2099-03-01", 1, 1, gained = 50), row("2099-03-01", 2, 2),
                row("2099-03-02", 1, 2, gained = 70), row("2099-03-02", 2, 1),
                row("2099-03-03", 1, 1, gained = 30),
            ),
            null,
        )

        assertEquals(listOf("octo/repo-1", "octo/repo-2", "octo/repo-1"), chapter.champions.map { it.fullName })
        assertEquals(listOf(50, 70, 30), chapter.champions.map { it.gained })
        assertEquals(listOf(RepoDays("octo/repo-1", 2, 1), RepoDays("octo/repo-2", 1, 1)), chapter.championCounts)
        assertEquals(3, chapter.days)
        assertEquals(2, chapter.repos)
        assertEquals(LocalDate.parse("2099-03-01"), chapter.firstDay)
        assertEquals(LocalDate.parse("2099-03-03"), chapter.lastDay)
    }

    @Test
    fun stayersAreOrderedByDaysInRanking() {
        val chapter = Chronicle.chapter(
            month,
            listOf(
                row("2099-03-01", 1, 1), row("2099-03-01", 2, 2),
                row("2099-03-02", 1, 3), row("2099-03-02", 5, 2),
                row("2099-03-03", 4, 2),
            ),
            null,
        )

        assertEquals(RepoDays("octo/repo-2", 3, 2), chapter.stayers.first())
    }

    @Test
    fun renamedRepoIsOneRepoUnderItsLatestName() {
        val chapter = Chronicle.chapter(
            month,
            listOf(row("2099-03-01", 1, 1, name = "octo/old"), row("2099-03-02", 1, 1, name = "octo/new")),
            null,
        )

        assertEquals(listOf(RepoDays("octo/new", 2, 1)), chapter.championCounts)
    }

    @Test
    fun newcomersAreReposFirstSeenInThatMonth() {
        val chapter = Chronicle.chapter(
            month,
            listOf(
                row("2099-03-10", 3, 1, firstSeen = "2099-03-08"),
                row("2099-03-11", 2, 1, firstSeen = "2099-03-08"),
                row("2099-03-10", 1, 2, firstSeen = "2099-02-20"),
                row("2099-03-10", 2, 3, firstSeen = null),
            ),
            null,
        )

        assertEquals(listOf(Newcomer("octo/repo-1", LocalDate.parse("2099-03-08"), 2, 2)), chapter.newcomers)
    }

    @Test
    fun fieldsCountEachRepoOnceAndCompareWithPreviousMonth() {
        val now = listOf(
            row("2099-03-01", 1, 1, language = "Rust", topics = listOf("llm", "agent")),
            row("2099-03-02", 1, 1, language = "Rust", topics = listOf("llm", "agent")),
            row("2099-03-01", 2, 2, language = "rust", topics = listOf("LLM")),
            row("2099-03-01", 3, 3, language = "Go", topics = listOf("llm")),
            row("2099-03-01", 4, 4, language = "Go"),
        )
        val before = listOf(
            row("2099-02-01", 1, 5, language = "Go", topics = listOf("llm")),
            row("2099-02-01", 2, 6, language = "Go"),
            row("2099-02-01", 3, 7, language = "Go"),
        )

        val chapter = Chronicle.chapter(month, now, before)

        // Rust는 0개에서 2개로, Go는 3개에서 2개로. 많이 늘어난 분야가 먼저 온다.
        assertEquals(listOf(FieldCount("rust", 2, 0), FieldCount("go", 2, 3)), chapter.languages)
        // 리포 하나뿐인 토픽(agent)은 지난달과 비교할 때는 싣지 않는다.
        assertEquals(listOf(FieldCount("llm", 3, 1)), chapter.topics)
    }

    @Test
    fun firstMonthHasNoComparison() {
        val chapter = Chronicle.chapter(month, listOf(row("2099-03-01", 1, 1, language = "Rust")), emptyList())

        assertEquals(listOf(FieldCount("rust", 1, null)), chapter.languages)
        assertNull(chapter.previousMonth)
    }

    @Test
    fun dexNumbersReposInOrderOfFirstAppearance() {
        val dex = Chronicle.dex(
            listOf(
                row("2099-03-01", 1, 7, gained = 40), row("2099-03-01", 2, 8, gained = 20),
                row("2099-03-02", 1, 9, gained = 90), row("2099-03-02", 2, 7, gained = 60),
                row("2099-03-03", 1, 7, gained = 10, name = "octo/renamed"),
            ),
        )

        assertEquals(3, dex.total)
        assertEquals(listOf(1, 2, 3), dex.entries.map { it.no })
        assertEquals(listOf("octo/renamed", "octo/repo-8", "octo/repo-9"), dex.entries.map { it.fullName })
        val first = dex.entries.first()
        assertEquals(3, first.days)
        assertEquals(2, first.wins)
        assertEquals(1, first.bestRank)
        assertEquals(60, first.peakGain)
        assertEquals(LocalDate.parse("2099-03-01"), first.firstDay)
        assertEquals(LocalDate.parse("2099-03-03"), first.lastDay)
    }

    @Test
    fun calendarListsEachDayInRankOrderAndMarksReposThatEntered() {
        val calendar = Chronicle.chapter(
            month,
            listOf(row("2099-03-02", 2, 1, gained = 20), row("2099-03-02", 1, 3, gained = 40), row("2099-03-01", 1, 1, gained = 30)),
            listOf(row("2099-02-28", 1, 2)),
        ).calendar

        assertEquals(listOf("2099-03-01", "2099-03-02"), calendar.map { it.day.toString() })
        assertEquals(listOf(30, 60), calendar.map { it.gained })
        assertEquals(listOf(true), calendar[0].items.map { it.entered })
        assertEquals(listOf("octo/repo-3" to true, "octo/repo-1" to false), calendar[1].items.map { it.fullName to it.entered })
    }

    @Test
    fun calendarUsesLastMonthToJudgeTheFirstDays() {
        fun full(day: LocalDate, gained: Int) = (1..Chronicle.TOP).map { row(day.toString(), it, it.toLong(), gained = gained) }
        val first = month.atDay(1)
        val previous = (1L..14L).flatMap { full(first.minusDays(it), 100) }

        assertEquals(HeatLevel.BUSY, Chronicle.chapter(month, full(first, 300), previous).calendar.single().heat?.level)
        assertNull(Chronicle.chapter(month, full(first, 300), null).calendar.single().heat)
    }
}
