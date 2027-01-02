package io.github.hiyuuna.trendtaker.auth

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ClientIpTest {

    @Test
    fun addressesInOneIpv6NetworkCountAsOne() {
        val first = ClientIp.network("2001:db8:7:1::1")

        assertEquals("2001:0db8:0007:0001::/64", first)
        assertEquals(first, ClientIp.network("2001:DB8:7:1:ffff:ffff:ffff:ffff"))
        assertNotEquals(first, ClientIp.network("2001:db8:7:2::1"))
    }

    @Test
    fun ipv4StaysAsItIs() {
        assertEquals("203.0.113.7", ClientIp.network("203.0.113.7"))
        assertEquals("203.0.113.7", ClientIp.network("::ffff:203.0.113.7"))
    }

    @Test
    fun valueThatIsNotAnAddressIsOnlyShortened() {
        assertEquals("not an address", ClientIp.network("not an address"))
        assertEquals("1:2:3", ClientIp.network("1:2:3"))
        assertEquals(45, ClientIp.network("x".repeat(5000)).length)
    }
}
