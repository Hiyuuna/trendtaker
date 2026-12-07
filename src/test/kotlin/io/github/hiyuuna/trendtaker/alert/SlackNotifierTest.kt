package io.github.hiyuuna.trendtaker.alert

import org.junit.jupiter.api.Test

class SlackNotifierTest {

    @Test
    fun skipsWhenWebhookIsNotSet() {
        SlackNotifier("").send("collect failed")
    }

    @Test
    fun doesNotThrowWhenSlackIsUnreachable() {
        SlackNotifier("http://127.0.0.1:1/hook").send("collect failed")
    }
}
