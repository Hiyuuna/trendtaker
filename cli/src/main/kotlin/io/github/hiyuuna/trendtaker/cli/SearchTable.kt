package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.mordant.rendering.TextAlign
import com.github.ajalt.mordant.rendering.Widget
import com.github.ajalt.mordant.table.table

fun searchTable(items: List<SearchItem>, width: Int = DEFAULT_WIDTH): Widget {
    val header = listOf("#", "리포", "언어", "별", "증가")
    val rows = items.map { item ->
        listOf(
            item.rank.toString(),
            item.fullName,
            item.language ?: "-",
            formatCount(item.stars),
            "+${formatCount(item.gained)}",
        )
    }
    val columns = header.indices.map { index -> listOf(header[index]) + rows.map { it[index] } }
    val descriptionWidth = flexibleWidth(width, columns)
    val showDescription = descriptionWidth >= MIN_FLEXIBLE_WIDTH

    return table {
        borderStyle = dimColor
        column(0) { align = TextAlign.RIGHT }
        column(3) { align = TextAlign.RIGHT }
        column(4) { align = TextAlign.RIGHT }
        header {
            style = dimColor
            if (showDescription) row(*header.toTypedArray(), "설명") else row(*header.toTypedArray())
        }
        body {
            items.zip(rows).forEach { (item, cells) ->
                val styled = listOf(cells[0], cells[1], cells[2], cells[3], gainColor(cells[4]))
                if (showDescription) {
                    row(*styled.toTypedArray(), dimColor(fitWidth(item.description, descriptionWidth)))
                } else {
                    row(*styled.toTypedArray())
                }
            }
        }
    }
}
