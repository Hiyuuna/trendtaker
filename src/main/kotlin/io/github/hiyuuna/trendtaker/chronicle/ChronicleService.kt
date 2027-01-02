package io.github.hiyuuna.trendtaker.chronicle

import io.github.hiyuuna.trendtaker.ai.AiWeeklySummaryController
import io.github.hiyuuna.trendtaker.collect.CollectFinishedEvent
import io.github.hiyuuna.trendtaker.collect.CollectRunRepository
import io.github.hiyuuna.trendtaker.collect.CompleteDay
import io.github.hiyuuna.trendtaker.collect.PickHoldRule
import io.github.hiyuuna.trendtaker.repo.RepoRepository
import io.github.hiyuuna.trendtaker.trend.TrendPeriod
import io.github.hiyuuna.trendtaker.trend.TrendService
import io.github.hiyuuna.trendtaker.trend.TrendSort
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.annotation.Order
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.sql.Date
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/**
 * 연대기. 날마다 일간 순위 상위 TOP개를 chronicle_days에 굳혀 두고, 그 기록으로 한 달의 장을 만든다.
 *
 * 왜 따로 저장하나: 순위 저장분은 40일 뒤에 지워지고 스냅샷도 오래되면 줄어든다.
 * 달이 지난 뒤에는 그 달의 순위를 다시 계산할 수 없어서, 화면에 나갔던 순위를 하루 몇 줄로 남긴다.
 * 서버 메모리가 빠듯하므로 장을 만들 때는 스냅샷을 읽지 않고 이 작은 표만 읽는다.
 */
@Service
class ChronicleService(
    private val jdbc: JdbcTemplate,
    private val tx: TransactionTemplate,
    private val trendService: TrendService,
    private val repoRepository: RepoRepository,
    private val completeDay: CompleteDay,
    private val collectRunRepository: CollectRunRepository,
    private val weeklyController: AiWeeklySummaryController,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    // 하루에 한 번만 바뀌는 값이라 요청 때 계산하지 않고, 기록을 적은 뒤에 한 번 계산해 둔다.
    @Volatile
    private var heat: DayHeat? = null

    /**
     * 수집이 끝났을 때와 서버가 켜질 때 돈다. 가장 최근의 끝난 날은 다시 적고(재수집으로 순위가 바뀔 수 있다),
     * 그 전 날들은 빠진 날만 채운다. 실패해도 순위 화면과는 상관없으니 로그만 남긴다.
     */
    @EventListener(ApplicationReadyEvent::class, CollectFinishedEvent::class)
    @Order(20)
    fun onCollectFinished() {
        try {
            val latest = completeDay.latest() ?: return
            // 믿기 어려운 수집(실패율이 높거나 한도로 멈춤) 뒤의 순위는 굳히지 않는다. 다음 수집 뒤에 다시 적는다.
            val hold = collectRunRepository.findTopByOrderByStartedAtDesc()?.let { PickHoldRule.reason(it) }
            if (hold == null) record(latest) else log.info("chronicle skipped for {}: {}", latest, hold)
            backfill(latest)
            refreshHeat()
        } catch (e: Exception) {
            log.warn("chronicle update failed: {}", e.message)
        }
    }

    /**
     * 빠진 지난 날을 채운다. 순위 저장분이 남아 있는 날만 채워서, 서버가 켜질 때 스냅샷으로 순위를 새로 계산하는 일이 없게 한다.
     * 저장분이 없는 날(40일보다 오래된 날)은 채울 수 없고, 그 날은 연대기에 빈 날로 남는다.
     */
    fun backfill(latest: LocalDate): Int {
        val recorded = jdbc.queryForList("SELECT DISTINCT day FROM chronicle_days WHERE day >= ?", Date::class.java, Date.valueOf(latest.minusDays(BACKFILL_DAYS)))
            .filterNotNull().mapTo(HashSet()) { it.toLocalDate() }
        var filled = 0
        for ((to, from) in trendService.recentDayPairs(BACKFILL_DAYS.toInt())) {
            if (to == latest || to in recorded) continue
            val stored = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ranking_store_runs WHERE to_day = ? AND from_day = ?",
                Int::class.java, Date.valueOf(to), Date.valueOf(from),
            ) ?: 0
            if (stored == 0) continue
            filled += if (record(to) > 0) 1 else 0
        }
        if (filled > 0) log.info("chronicle backfilled {} days", filled)
        return filled
    }

    /** 그날 일간 순위 상위 TOP개를 적는다. 이미 적힌 날이면 지우고 다시 적는다. 적은 줄 수를 돌려준다. */
    fun record(day: LocalDate): Int {
        val trend = trendService.trending(Chronicle.TOP, day, TrendPeriod.DAY, TrendSort.GAINED, null)
        // 그날 수집이 없었으면 trending이 그 전 날의 순위를 돌려준다. 다른 날 순위를 이 날로 적지 않는다.
        if (trend.to != day || trend.items.isEmpty()) return 0
        val repos = repoRepository.findAllByFullNames(trend.items.map { it.fullName.lowercase() })
            .associateBy { it.fullName.lowercase() }
        val rows = trend.items.mapNotNull { item ->
            val repo = repos[item.fullName.lowercase()] ?: return@mapNotNull null
            ChronicleRow(
                day, item.rank, repo.id, item.fullName, item.stars, item.gained, item.language, item.topics,
                LocalDate.ofInstant(repo.firstSeenAt, ZoneOffset.UTC),
            )
        }
        tx.executeWithoutResult {
            jdbc.update("DELETE FROM chronicle_days WHERE day = ?", Date.valueOf(day))
            jdbc.batchUpdate(
                """
                INSERT INTO chronicle_days (day, day_rank, repo_id, full_name, stars, gained, language, topics, first_seen_on)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                rows.map {
                    arrayOf<Any?>(
                        Date.valueOf(it.day), it.rank, it.repoId, it.fullName, it.stars, it.gained, it.language,
                        it.topics.joinToString(",").ifEmpty { null }, it.firstSeenOn?.let(Date::valueOf),
                    )
                },
            )
        }
        return rows.size
    }

    /** 가장 최근 날의 화제성. DB를 읽지 않는다. */
    fun heat(): DayHeat? = heat

    /** 최근 기록 백여 줄만 읽어 화제성을 다시 계산한다. */
    fun refreshHeat() {
        heat = DayHeats(
            jdbc.query(
                """
                SELECT day, repo_id, gained FROM chronicle_days
                WHERE day >= (SELECT MAX(day) FROM chronicle_days) - INTERVAL ? DAY
                """.trimIndent(),
                { rs, _ -> HeatRow(rs.getDate(1).toLocalDate(), rs.getLong(2), rs.getInt(3)) },
                DayHeats.BASE_DAYS,
            ),
        ).latest()
    }

    /** 기록이 있는 달 목록, 최근 달부터. */
    fun months(): List<String> =
        jdbc.queryForList("SELECT DISTINCT DATE_FORMAT(day, '%Y-%m') FROM chronicle_days ORDER BY 1 DESC", String::class.java).filterNotNull()

    /** 한 달의 장. 기록이 하루도 없는 달이면 null. */
    fun chapter(month: YearMonth): ChronicleChapter? {
        val rows = rowsOf(month)
        if (rows.isEmpty()) return null
        val months = months()
        val index = months.indexOf(month.toString())
        val chapter = Chronicle.chapter(month, rows, rowsOf(month.minusMonths(1)))
        return chapter.copy(
            weeklies = weeklyController.between(month.atDay(1), month.atEndOfMonth()),
            // months는 최근 달부터라 앞 칸이 다음 달, 뒤 칸이 이전 달이다.
            nextMonth = months.getOrNull(index - 1),
            previousMonth = months.getOrNull(index + 1),
        )
    }

    /**
     * 도감. 기록 전체를 읽지만 하루 TOP줄씩이라 1년에 수천 줄이고, 토픽은 쓰지 않아 읽지 않는다.
     * 기록이 훨씬 많이 쌓이면 리포별 집계를 따로 저장하는 쪽으로 바꾼다.
     */
    fun dex(): ChronicleDex = Chronicle.dex(
        jdbc.query(
            "SELECT day, day_rank, repo_id, full_name, stars, gained, language FROM chronicle_days ORDER BY day, day_rank",
        ) { rs, _ ->
            ChronicleRow(
                rs.getDate(1).toLocalDate(), rs.getInt(2), rs.getLong(3), rs.getString(4), rs.getInt(5), rs.getInt(6),
                rs.getString(7), emptyList(), null,
            )
        },
    )

    private fun rowsOf(month: YearMonth): List<ChronicleRow> = jdbc.query(
        """
        SELECT day, day_rank, repo_id, full_name, stars, gained, language, topics, first_seen_on
        FROM chronicle_days WHERE day >= ? AND day <= ? ORDER BY day, day_rank
        """.trimIndent(),
        { rs, _ ->
            ChronicleRow(
                rs.getDate(1).toLocalDate(), rs.getInt(2), rs.getLong(3), rs.getString(4), rs.getInt(5), rs.getInt(6),
                rs.getString(7), rs.getString(8)?.split(',')?.filter { it.isNotBlank() } ?: emptyList(),
                rs.getDate(9)?.toLocalDate(),
            )
        },
        Date.valueOf(month.atDay(1)), Date.valueOf(month.atEndOfMonth()),
    )

    companion object {
        // 순위 저장분이 남는 기간(40일) 안쪽만 본다.
        const val BACKFILL_DAYS = 35L
    }
}
