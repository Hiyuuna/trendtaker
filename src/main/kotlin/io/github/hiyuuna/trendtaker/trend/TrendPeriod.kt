package io.github.hiyuuna.trendtaker.trend

enum class TrendPeriod(val days: Long) {
    DAY(1),
    WEEK(7),
    MONTH(30),
    ;

    companion object {
        fun from(value: String): TrendPeriod? = entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}
