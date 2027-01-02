package io.github.hiyuuna.trendtaker.web

import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BodySizeLimitTest {

    private val response = MockHttpServletResponse()
    private val chain = MockFilterChain()

    private fun send(bytes: Int, edit: (MockHttpServletRequest) -> Unit = {}) {
        val request = MockHttpServletRequest("POST", "/saved").apply { setContent(ByteArray(bytes)) }.also(edit)
        BodySizeLimit().doFilter(request, response, chain)
    }

    @Test
    fun bodyAtTheLimitPasses() {
        send(BodySizeLimit.MAX_BYTES.toInt())

        assertEquals(200, response.status)
        assertNotNull(chain.request)
    }

    @Test
    fun largerBodyIsRejectedBeforeItIsRead() {
        send(BodySizeLimit.MAX_BYTES.toInt() + 1)

        assertEquals(413, response.status)
        assertNull(chain.request)
    }

    @Test
    fun bodyWithoutLengthIsRejected() {
        send(10) { it.addHeader("Transfer-Encoding", "chunked") }

        assertEquals(411, response.status)
        assertNull(chain.request)
    }

    @Test
    fun requestWithoutBodyPasses() {
        BodySizeLimit().doFilter(MockHttpServletRequest("GET", "/trending"), response, chain)

        assertNotNull(chain.request)
    }
}
