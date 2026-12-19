package io.github.hiyuuna.trendtaker.cli

private const val INDENT = "   "
private const val MAX_SUMMARY_WIDTH = 72

/**
 * 순위표 아래에 붙이는 AI 요약 묶음. 요약이 있는 리포만, 순위 순서대로 보여 준다.
 * 요약은 AI가 쓴 글이라 터미널 제어 문자를 지우고 폭에 맞춰 줄을 나눈다.
 */
fun aiSummaryBlock(ranked: List<String>, summaries: Map<String, String>, terminalWidth: Int = DEFAULT_WIDTH): String? {
    val width = minOf(terminalWidth - INDENT.length - 2, MAX_SUMMARY_WIDTH).coerceAtLeast(20)
    val out = mutableListOf<String>()
    ranked.forEachIndexed { index, name ->
        val summary = summaries[name] ?: return@forEachIndexed
        out += dimColor("${index + 1}. ") + blueColor(fitWidth(name, width))
        wrap(summary, width).forEach { out += INDENT + dimColor(it) }
    }
    if (out.isEmpty()) return null
    return (listOf(pinkColor("AI 요약") + dimColor(" · 수집한 숫자와 README만 근거로 AI가 쓴 설명")) + out).joinToString("\n")
}

/** 같은 날 순위에 대한 요약만 쓴다. 날짜가 다르면 다른 날 순위의 설명이라 붙이지 않는다. */
fun summariesFor(day: String?, response: AiSummaryResponse?): Map<String, String> {
    if (day == null || response == null || response.day != day) return emptyMap()
    return response.items.associate { it.fullName to it.summary }
}
