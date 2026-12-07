package io.github.hiyuuna.trendtaker.cli

import com.github.ajalt.mordant.rendering.TextColors
import com.github.ajalt.mordant.rendering.TextStyle
import com.github.ajalt.mordant.rendering.TextStyles
import java.time.LocalDate
import java.time.temporal.ChronoUnit

val tealColor = TextColors.rgb("#38d9a9")
val blueColor = TextColors.rgb("#4dabf7")
val pinkColor = TextColors.rgb("#f778ba")

private val FULL_NAME = Regex("^[A-Za-z0-9-]+/[A-Za-z0-9._-]+$")
private const val MAX_CARD_WIDTH = 72
private const val LABEL_WIDTH = 12
private const val NUMBER_WIDTH = 8

/** 오늘 고른 리포를 터미널용 카드 글자로 만든다. 화면 탭의 잡지형 카드를 글자로 옮긴 모양이다. */
fun pickCard(pick: PickItem, terminalWidth: Int = DEFAULT_WIDTH): String {
    val width = minOf(terminalWidth - 2, MAX_CARD_WIDTH).coerceAtLeast(30)
    val line = dimColor("─".repeat(width))
    val out = mutableListOf<String>()

    val date = pick.pickedOn.replace('-', '.')
    out += spread("오늘의 리포", date, width).let { dimColor(it) }
    out += line
    out += tealColor(badge(pick))
    out += ""
    val title = pick.descriptionKo ?: pick.description ?: pick.fullName
    wrap(title, width).forEach { out += TextStyles.bold(it) }
    out += ""

    val meta = buildList {
        add(blueColor(pick.fullName))
        pick.language?.let { add(it) }
        ageDays(pick)?.let { add("만든 지 ${it}일") }
        add("누적 별 ${formatCount(pick.stars)}")
    }
    out += meta.joinToString(dimColor(" · "))
    if (pick.descriptionKo != null && pick.description != null) {
        out += dimColor(fitWidth(pick.description, width))
    }
    out += line

    out += statLine("별 증가량", signed(pick.gained), tealColor, "(in one day)", pick.gained7d?.let { "${signed(it)} (in one week)" })
    out += statLine(
        "포크 증가량", pick.forksGained?.let { signed(it) } ?: "-", tealColor, "(in one day)",
        pick.forksGained7d?.let { "${signed(it)} (in one week)" },
    )
    out += statLine(
        "열린 PR", pick.openPrs?.let { formatCount(it) } ?: "-", blueColor, "(open now)",
        pick.openIssues?.let { "이슈 ${formatCount(it)}" },
    )
    val sponsors = when {
        pick.sponsors == null -> "-"
        pick.sponsors > 0 -> formatCount(pick.sponsors)
        else -> "아직 없음"
    }
    out += statLine("♥ 후원자", sponsors, pinkColor, "(sponsors)", null)
    out += line

    if (pick.topics.isNotEmpty()) out += dimColor(pick.topics.take(8).joinToString(" ") { "#$it" })
    if (FULL_NAME.matches(pick.fullName)) out += blueColor("https://github.com/${pick.fullName}")
    return out.joinToString("\n")
}

fun badge(pick: PickItem): String =
    if (pick.source == "rising" && pick.ratio != null) {
        String.format(java.util.Locale.US, "급상승 · 평소의 %.1f배", pick.ratio)
    } else {
        "하루 별 증가 ${pick.sourceRank}위"
    }

fun signed(value: Int): String = if (value > 0) "+${formatCount(value)}" else formatCount(value)

fun ageDays(pick: PickItem): Long? = try {
    val created = LocalDate.parse(pick.createdAt?.take(10) ?: return null)
    ChronoUnit.DAYS.between(created, LocalDate.parse(pick.pickedOn)).takeIf { it >= 0 }
} catch (e: Exception) {
    null
}

/** 한글은 두 칸으로 세면서 폭에 맞춰 줄을 나눈다. */
fun wrap(text: String, width: Int): List<String> {
    val lines = mutableListOf<String>()
    var current = StringBuilder()
    for (word in text.replace(Regex("\\s+"), " ").trim().split(' ')) {
        val candidate = if (current.isEmpty()) word else "$current $word"
        if (displayWidth(candidate) <= width || current.isEmpty()) {
            current = StringBuilder(candidate)
        } else {
            lines += current.toString()
            current = StringBuilder(word)
        }
    }
    if (current.isNotEmpty()) lines += current.toString()
    return lines.map { if (displayWidth(it) > width) fitWidth(it, width) else it }
}

private fun spread(left: String, right: String, width: Int): String {
    val gap = (width - displayWidth(left) - displayWidth(right)).coerceAtLeast(1)
    return left + " ".repeat(gap) + right
}

private fun pad(text: String, width: Int): String = text + " ".repeat((width - displayWidth(text)).coerceAtLeast(1))

private fun statLine(label: String, number: String, color: TextStyle, note: String, extra: String?): String {
    val base = pad(label, LABEL_WIDTH) + color(TextStyles.bold(pad(number, NUMBER_WIDTH))) + dimColor(pad(note, 15))
    return if (extra != null) base + dimColor(extra) else base.trimEnd()
}
