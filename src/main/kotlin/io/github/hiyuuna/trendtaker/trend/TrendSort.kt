package io.github.hiyuuna.trendtaker.trend

enum class TrendSort {
    GAINED, RATE, FORKS, HOT, ISSUES, INTEREST, ;

    companion object {
        fun from(value: String): TrendSort? = entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}
