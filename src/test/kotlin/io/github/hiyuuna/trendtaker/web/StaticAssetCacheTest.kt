package io.github.hiyuuna.trendtaker.web

import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.web.bind.annotation.RestController

@WebMvcTest(StaticAssetCacheTest.NoController::class)
class StaticAssetCacheTest(@Autowired val mockMvc: MockMvc) {

    @RestController
    class NoController

    @Test
    fun hashedAssetsAreCachedForAYear() {
        mockMvc.get("/assets/cache-test.js").andExpect {
            status { isOk() }
            header { string("Cache-Control", containsString("max-age=31536000")) }
            header { string("Cache-Control", containsString("immutable")) }
        }
    }
}
