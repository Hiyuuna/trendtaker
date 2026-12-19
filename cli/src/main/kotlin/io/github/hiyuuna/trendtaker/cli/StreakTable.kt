package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.mordant.rendering.TextAlign
import com.github.ajalt.mordant.rendering.Widget
import com.github.ajalt.mordant.table.Borders
import com.github.ajalt.mordant.table.table

/** 웹의 스트릭 배지와 같은 문구. 끝난 스트릭은 언제 끝났는지 붙인다. */
fun streakBadge(item: StreakItem): String {
    val tier = if (item.tier == "TOP") "Top 10" else "Top 100"
    return if (item.active) "$tier ${item.days}일째" else "$tier ${item.days}일, ${item.lastOn} 종료"
}

/** 스트릭 표. 이어지는 중인 것을 먼저, Top 10은 분홍, Top 100은 청록, 끝난 것은 회색으로 보여 준다. */
fun streakTable(items: List<StreakItem>, width: Int = DEFAULT_WIDTH): Widget {
    val header = listOf("#", "리포", "배지", "시작")
    val rawRows = items.mapIndexed { index, item ->
        listOf((index + 1).toString(), item.fullName, streakBadge(item), item.startedOn)
    }
    val nameWidth = shrinkColumn(width, columnsOf(header, rawRows), NAME_COLUMN, MIN_NAME_WIDTH)

    return table {
        tableBorders = Borders.NONE
        cellBorders = Borders.NONE
        column(0) { align = TextAlign.RIGHT }
        header {
            style = dimColor
            row(*header.toTypedArray())
        }
        body {
            items.zip(rawRows).forEach { (item, cells) ->
                val name = fitWidth(cells[1], nameWidth)
                val color = when {
                    !item.active -> dimColor
                    item.tier == "TOP" -> pinkColor
                    else -> tealColor
                }
                row(dimColor(cells[0]), name, color(cells[2]), dimColor(cells[3]))
            }
        }
    }
}
