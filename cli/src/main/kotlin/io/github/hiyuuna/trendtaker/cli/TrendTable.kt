package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.mordant.rendering.TextAlign
import com.github.ajalt.mordant.rendering.Widget
import com.github.ajalt.mordant.table.Borders
import com.github.ajalt.mordant.table.table
import java.util.Locale

const val DEFAULT_WIDTH = 120

/** 순위표. 줄 구분선 없이 숫자만 오른쪽 정렬해서 한 화면에 많이 보이게 한다. */
fun trendTable(items: List<TrendItem>, width: Int = DEFAULT_WIDTH): Widget {
    val header = listOf("#", "리포", "별", "증가", "증가율")
    val rawRows = items.map { item ->
        listOf(
            item.rank.toString(),
            item.fullName,
            formatCount(item.stars),
            "+${formatCount(item.gained)}",
            growthRate(item.stars, item.gained),
        )
    }
    val nameWidth = shrinkColumn(width, columnsOf(header, rawRows), NAME_COLUMN, MIN_NAME_WIDTH)
    val rows = rawRows.map { cells -> cells.toMutableList().also { it[NAME_COLUMN] = fitWidth(it[NAME_COLUMN], nameWidth) } }

    return table {
        tableBorders = Borders.NONE
        cellBorders = Borders.NONE
        column(0) { align = TextAlign.RIGHT }
        column(2) { align = TextAlign.RIGHT }
        column(3) { align = TextAlign.RIGHT }
        column(4) { align = TextAlign.RIGHT }
        header {
            style = dimColor
            row(*header.toTypedArray())
        }
        body {
            rows.forEach { cells ->
                row(dimColor(cells[0]), cells[1], cells[2], gainColor(cells[3]), gainColor(cells[4]))
            }
        }
    }
}

fun formatCount(value: Int): String = String.format(Locale.US, "%,d", value)

fun growthRate(stars: Int, gained: Int): String {
    val before = stars - gained
    if (before <= 0) return "-"
    return String.format(Locale.US, "%.1f%%", gained * 100.0 / before)
}
