package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.mordant.rendering.TextAlign
import com.github.ajalt.mordant.rendering.Widget
import com.github.ajalt.mordant.table.table

fun searchTable(items: List<SearchItem>): Widget = table {
    borderStyle = dimColor
    column(0) { align = TextAlign.RIGHT }
    column(3) { align = TextAlign.RIGHT }
    column(4) { align = TextAlign.RIGHT }
    header {
        style = dimColor
        row("#", "리포", "언어", "별", "증가", "설명")
    }
    body {
        items.forEach { item ->
            row(
                item.rank,
                item.fullName,
                item.language ?: "-",
                formatCount(item.stars),
                gainColor("+${formatCount(item.gained)}"),
                dimColor(shortText(item.description, DESCRIPTION_LENGTH)),
            )
        }
    }
}

fun shortText(text: String?, max: Int): String {
    if (text.isNullOrBlank()) return "-"
    val oneLine = text.replace(Regex("\\s+"), " ").trim()
    if (oneLine.length <= max) return oneLine
    return oneLine.take(max - 1) + "…"
}

private const val DESCRIPTION_LENGTH = 40
