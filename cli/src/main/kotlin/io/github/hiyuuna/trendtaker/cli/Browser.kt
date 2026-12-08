package io.github.hiyuuna.trendtaker.cli

import java.util.concurrent.TimeUnit

const val SITE_URL = "https://trendtaker.dev"

private val FULL_NAME = Regex("^[A-Za-z0-9-]+/[A-Za-z0-9._-]+$")

/** owner/name 형식일 때만 GitHub 주소를 만든다. 웹 화면과 같은 규칙이다. */
fun githubUrl(fullName: String): String? =
    if (FULL_NAME.matches(fullName)) "https://github.com/$fullName" else null

/** open 명령이 열 주소. 리포를 안 주면 trendtaker.dev, 형식이 이상하면 null. */
fun openTarget(repo: String?): String? = if (repo == null) SITE_URL else githubUrl(repo)

/** 운영체제마다 기본 브라우저로 주소를 여는 명령. 셸을 거치지 않고 인자로만 넘긴다. */
fun browserCommand(url: String, osName: String = System.getProperty("os.name").orEmpty()): List<String> = when {
    osName.startsWith("Mac") -> listOf("open", url)
    osName.startsWith("Windows") -> listOf("rundll32", "url.dll,FileProtocolHandler", url)
    else -> listOf("xdg-open", url)
}

/** 브라우저로 열고, 못 열면 false를 돌려준다. */
fun openInBrowser(url: String): Boolean = try {
    val process = ProcessBuilder(browserCommand(url))
        .redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .start()
    !process.waitFor(OPEN_TIMEOUT_SECONDS, TimeUnit.SECONDS) || process.exitValue() == 0
} catch (e: Exception) {
    false
}

private const val OPEN_TIMEOUT_SECONDS = 5L
