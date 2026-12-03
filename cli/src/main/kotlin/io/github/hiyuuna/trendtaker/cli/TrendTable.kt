package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.mordant.rendering.TextAlign
import com.github.ajalt.mordant.rendering.TextColors
import com.github.ajalt.mordant.rendering.Widget
import com.github.ajalt.mordant.table.table
import java.util.Locale

val gainColor = TextColors.rgb("#3DF72F")
val dimColor = TextColors.gray

const val DEFAULT_WIDTH = 120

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
    val columns = columnsOf(header, rows)
    val urlWidth = flexibleWidth(width, columns)
    val showUrl = urlWidth >= MIN_FLEXIBLE_WIDTH

    return table {
        borderStyle = dimColor
        column(0) { align = TextAlign.RIGHT }
        column(2) { align = TextAlign.RIGHT }
        column(3) { align = TextAlign.RIGHT }
        column(4) { align = TextAlign.RIGHT }
        header {
            style = dimColor
            if (showUrl) row(*header.toTypedArray(), "주소") else row(*header.toTypedArray())
        }
        body {
            items.zip(rows).forEach { (item, cells) ->
                val styled = listOf(cells[0], cells[1], cells[2], gainColor(cells[3]), gainColor(cells[4]))
                if (showUrl) {
                    row(*styled.toTypedArray(), dimColor(fitWidth(shortUrl(item.htmlUrl), urlWidth)))
                } else {
                    row(*styled.toTypedArray())
                }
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

fun shortUrl(url: String): String = url.removePrefix("https://").removePrefix("http://")
