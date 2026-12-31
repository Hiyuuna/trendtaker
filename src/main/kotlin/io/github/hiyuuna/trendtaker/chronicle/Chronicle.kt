package io.github.hiyuuna.trendtaker.chronicle

import io.github.hiyuuna.trendtaker.ai.AiWeeklyResponse
import java.time.LocalDate
import java.time.YearMonth

/** 연대기에 굳혀 둔 하루치 순위 한 줄. */
data class ChronicleRow(
    val day: LocalDate,
    val rank: Int,
    val repoId: Long,
    val fullName: String,
    val stars: Int,
    val gained: Int,
    val language: String?,
    val topics: List<String>,
    val firstSeenOn: LocalDate?,
)

data class ChampionDay(val day: LocalDate, val fullName: String, val gained: Int)

/** 리포가 그 달에 며칠 동안 있었는지(1위였던 날 수, 순위에 든 날 수). */
data class RepoDays(val fullName: String, val days: Int, val bestRank: Int)

data class Newcomer(val fullName: String, val firstSeenOn: LocalDate, val bestRank: Int, val days: Int)

/** 분야(언어, 토픽)에 든 리포 수. 지난달 장이 없으면 previousRepos는 null이다. */
data class FieldCount(val name: String, val repos: Int, val previousRepos: Int?)

data class CalendarItem(val rank: Int, val fullName: String, val gained: Int, val entered: Boolean)

/** 달력 한 칸. 견줄 기록이 모자란 날은 heat가 null이다. */
data class CalendarDay(val day: LocalDate, val gained: Int, val heat: DayHeat?, val items: List<CalendarItem>)

data class ChronicleChapter(
    val month: String,
    val firstDay: LocalDate?,
    val lastDay: LocalDate?,
    val days: Int,
    val repos: Int,
    val champions: List<ChampionDay>,
    val championCounts: List<RepoDays>,
    val newcomers: List<Newcomer>,
    val stayers: List<RepoDays>,
    val languages: List<FieldCount>,
    val topics: List<FieldCount>,
    val calendar: List<CalendarDay> = emptyList(),
    val weeklies: List<AiWeeklyResponse> = emptyList(),
    val previousMonth: String? = null,
    val nextMonth: String? = null,
)

data class ChronicleIndex(val months: List<String>)

/**
 * 도감 한 칸. 일간 순위 TOP 안에 한 번이라도 든 리포 하나의 기록이다.
 * 번호는 처음 등장한 순서(같은 날이면 그날 순위 순)다.
 */
data class DexEntry(
    val no: Int,
    val fullName: String,
    val language: String?,
    val firstDay: LocalDate,
    val lastDay: LocalDate,
    val days: Int,
    val bestRank: Int,
    val wins: Int,
    val peakGain: Int,
    val stars: Int,
)

data class ChronicleDex(val total: Int, val firstDay: LocalDate?, val lastDay: LocalDate?, val entries: List<DexEntry>)

/**
 * 굳혀 둔 하루치 순위들로 한 달의 장을 만든다. DB를 읽지 않는 계산만 모아 둬서 값으로 바로 테스트한다.
 * 한 달에 많아야 31일 x TOP줄이라 요청 때마다 계산해도 가볍다.
 */
object Chronicle {
    /** 하루에 굳혀 두는 순위 수. */
    const val TOP = 10
    private const val LIST = 5
    private const val FIELDS = 6

    fun chapter(month: YearMonth, rows: List<ChronicleRow>, previous: List<ChronicleRow>?): ChronicleChapter {
        val days = rows.map { it.day }.distinct().sorted()
        // 같은 리포가 이름을 바꿨을 수 있어서 리포 번호로 묶고, 이름은 그 달의 마지막 기록을 쓴다.
        val byRepo = rows.groupBy { it.repoId }
        val nameOf = byRepo.mapValues { (_, list) -> list.maxBy { it.day }.fullName }

        val champions = rows.filter { it.rank == 1 }.sortedBy { it.day }
            .map { ChampionDay(it.day, nameOf.getValue(it.repoId), it.gained) }
        val championCounts = rows.filter { it.rank == 1 }.groupBy { it.repoId }
            .map { (id, list) -> RepoDays(nameOf.getValue(id), list.size, 1) }
            .sortedWith(compareByDescending<RepoDays> { it.days }.thenBy { it.fullName })

        val stayers = byRepo.map { (id, list) -> RepoDays(nameOf.getValue(id), list.map { it.day }.distinct().size, list.minOf { it.rank }) }
            .sortedWith(compareByDescending<RepoDays> { it.days }.thenBy { it.bestRank }.thenBy { it.fullName })
            .take(LIST)

        // 이달에 처음 수집됐는데 순위에 든 리포. 사이트가 기록을 시작한 첫 달에는 모든 리포가 여기에 든다.
        val newcomers = byRepo.mapNotNull { (id, list) ->
            val seen = list.firstNotNullOfOrNull { it.firstSeenOn } ?: return@mapNotNull null
            if (YearMonth.from(seen) != month) return@mapNotNull null
            Newcomer(nameOf.getValue(id), seen, list.minOf { it.rank }, list.map { it.day }.distinct().size)
        }.sortedWith(compareBy<Newcomer> { it.bestRank }.thenByDescending { it.days }.thenBy { it.fullName }).take(LIST)

        return ChronicleChapter(
            month = month.toString(),
            firstDay = days.firstOrNull(),
            lastDay = days.lastOrNull(),
            days = days.size,
            repos = byRepo.size,
            champions = champions,
            championCounts = championCounts,
            newcomers = newcomers,
            stayers = stayers,
            languages = fields(rows, previous) { listOfNotNull(it.language?.takeIf(String::isNotBlank)) },
            topics = fields(rows, previous) { it.topics },
            calendar = calendar(rows, previous.orEmpty(), nameOf),
        )
    }

    /** 날짜별 상위 목록과 화제성. 달 초의 평소 값은 지난달 기록까지 봐야 나온다. */
    private fun calendar(rows: List<ChronicleRow>, previous: List<ChronicleRow>, nameOf: Map<Long, String>): List<CalendarDay> {
        val heats = DayHeats((previous + rows).map { HeatRow(it.day, it.repoId, it.gained) })
        return rows.groupBy { it.day }.toSortedMap().map { (day, list) ->
            CalendarDay(
                day, list.sumOf { it.gained }, heats.of(day),
                list.sortedBy { it.rank }.map { CalendarItem(it.rank, nameOf.getValue(it.repoId), it.gained, heats.isNew(day, it.repoId)) },
            )
        }
    }

    /** 기록 전체로 도감을 만든다. 이름, 언어, 별 수는 그 리포의 마지막 기록을 쓴다. */
    fun dex(rows: List<ChronicleRow>): ChronicleDex {
        val entries = rows.groupBy { it.repoId }.values
            .map { list ->
                val first = list.minWith(compareBy<ChronicleRow> { it.day }.thenBy { it.rank })
                val last = list.maxBy { it.day }
                first to DexEntry(
                    0, last.fullName, last.language, first.day, last.day, list.map { it.day }.distinct().size,
                    list.minOf { it.rank }, list.count { it.rank == 1 }, list.maxOf { it.gained }, last.stars,
                )
            }
            .sortedWith(compareBy({ it.first.day }, { it.first.rank }))
            .mapIndexed { index, (_, entry) -> entry.copy(no = index + 1) }
        return ChronicleDex(entries.size, rows.minOfOrNull { it.day }, rows.maxOfOrNull { it.day }, entries)
    }

    /**
     * 분야별로 그 달 순위에 든 리포 수를 센다(같은 리포가 여러 날 들어도 한 번).
     * 지난달이 있으면 많이 늘어난 순, 없으면 많은 순으로 FIELDS개.
     */
    private fun fields(rows: List<ChronicleRow>, previous: List<ChronicleRow>?, keys: (ChronicleRow) -> List<String>): List<FieldCount> {
        val now = count(rows, keys)
        val before = previous?.takeIf { it.isNotEmpty() }?.let { count(it, keys) }
        return now.map { (name, repos) -> FieldCount(name, repos, before?.let { it[name] ?: 0 }) }
            .sortedWith(
                compareByDescending<FieldCount> { if (it.previousRepos == null) 0 else it.repos - it.previousRepos }
                    .thenByDescending { it.repos }.thenBy { it.name },
            )
            .filter { it.repos >= 2 || before == null }
            .take(FIELDS)
    }

    private fun count(rows: List<ChronicleRow>, keys: (ChronicleRow) -> List<String>): Map<String, Int> {
        val repos = HashMap<String, MutableSet<Long>>()
        rows.forEach { row -> keys(row).forEach { key -> repos.getOrPut(key.lowercase()) { HashSet() }.add(row.repoId) } }
        return repos.mapValues { it.value.size }
    }
}
