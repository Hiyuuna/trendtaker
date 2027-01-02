package io.github.hiyuuna.trendtaker.auth

import jakarta.servlet.http.HttpServletRequest
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * 요청한 사람의 IP. 사이트 앞에 Cloudflare가 있어서 서버가 보는 주소는 Cloudflare 서버다.
 * Cloudflare가 실제 주소를 CF-Connecting-IP로 넘겨 주므로 그 값을 먼저 쓴다.
 * 이 헤더는 누구나 붙일 수 있어서, 서버가 Cloudflare를 거친 요청만 받을 때만 믿을 수 있다.
 * IP는 가입, 로그인 횟수를 셀 때 메모리에서만 쓰고 저장하지 않는다.
 *
 * IPv6는 집 하나가 주소를 2^64개 받아서, 주소를 바꿔 가며 보내면 횟수 제한이 걸리지 않는다. 그래서 앞 64비트까지만 본다.
 */
object ClientIp {
    private const val MAX_LENGTH = 45
    private val IPV6 = Regex("^[0-9a-fA-F:.]*:[0-9a-fA-F:.]*$")

    fun of(request: HttpServletRequest): String = network(raw(request))

    /** IPv4는 그대로, IPv6는 앞 64비트만 남긴다. */
    internal fun network(ip: String): String {
        val text = ip.take(MAX_LENGTH)
        if (!IPV6.matches(text)) return text
        // 콜론이 든 주소 모양만 넘기므로 이름을 찾으러 DNS에 묻지 않는다.
        val bytes = try {
            InetAddress.getByName(text).address
        } catch (e: UnknownHostException) {
            return text
        }
        if (bytes.size != 16) return bytes.joinToString(".") { (it.toInt() and 0xff).toString() }
        return bytes.take(8).chunked(2).joinToString(":") { (a, b) -> "%02x%02x".format(a, b) } + "::/64"
    }

    private fun raw(request: HttpServletRequest): String =
        request.getHeader("CF-Connecting-IP")?.trim()?.takeIf { it.isNotEmpty() }
            ?: request.getHeader("X-Real-IP")?.trim()?.takeIf { it.isNotEmpty() }
            ?: request.remoteAddr
}
