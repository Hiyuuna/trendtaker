package io.github.hiyuuna.trendtaker.alert

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals

class SlackNotifierTest {

    private val received = CopyOnWriteArrayList<String>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            received += exchange.requestURI.path
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"

    @AfterEach
    fun stop() = server.stop(0)

    @Test
    fun skipsWhenWebhookIsNotSet() {
        SlackNotifier("", "").send("collect failed")
        SlackNotifier("", "").alert("collect failed")
    }

    @Test
    fun doesNotThrowWhenSlackIsUnreachable() {
        SlackNotifier("http://127.0.0.1:1/hook", "").send("collect failed")
    }

    @Test
    fun alertGoesToAlertWebhookAndSendToMainWebhook() {
        val notifier = SlackNotifier("$base/log", "$base/alert")

        notifier.send("collect done")
        notifier.alert("collect failed")

        assertEquals(listOf("/log", "/alert"), received.toList())
    }

    @Test
    fun alertFallsBackToMainWebhookWhenAlertWebhookIsNotSet() {
        SlackNotifier("$base/log", "").alert("collect failed")

        assertEquals(listOf("/log"), received.toList())
    }
}
