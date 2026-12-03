package io.github.hiyuuna.trendtaker.cli

fun displayWidth(text: String): Int =
    text.codePoints().toArray().sumOf { if (isWide(it)) 2 else 1 }

fun fitWidth(text: String?, max: Int): String {
    if (text.isNullOrBlank()) return "-"
    val oneLine = text.replace(Regex("\\s+"), " ").trim()
    if (displayWidth(oneLine) <= max) return oneLine
    val builder = StringBuilder()
    var used = 0
    for (codePoint in oneLine.codePoints().toArray()) {
        val width = if (isWide(codePoint)) 2 else 1
        if (used + width > max - 1) break
        builder.appendCodePoint(codePoint)
        used += width
    }
    return builder.append("…").toString()
}

fun flexibleWidth(terminalWidth: Int, fixedColumns: List<List<String>>): Int {
    val fixed = fixedColumns.sumOf { column -> column.maxOf { displayWidth(it) } + CELL_PADDING }
    val borders = fixedColumns.size + 2
    return terminalWidth - fixed - borders - CELL_PADDING
}

const val MIN_FLEXIBLE_WIDTH = 10

private const val CELL_PADDING = 2

private fun isWide(codePoint: Int): Boolean =
    codePoint in 0x1100..0x115F ||
        codePoint in 0x2E80..0xA4CF ||
        codePoint in 0xAC00..0xD7A3 ||
        codePoint in 0xF900..0xFAFF ||
        codePoint in 0xFE30..0xFE4F ||
        codePoint in 0xFF00..0xFF60 ||
        codePoint in 0xFFE0..0xFFE6 ||
        codePoint in 0x20000..0x3FFFD
