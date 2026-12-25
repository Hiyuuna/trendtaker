package io.github.hiyuuna.trendtaker.auth

import jakarta.servlet.http.Cookie
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.BDDMockito.given
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import java.time.Instant
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@WebMvcTest(AuthController::class, properties = ["auth.enabled=true", "trendtaker.public-url=https://trendtaker.dev"])
class AuthControllerTest(@Autowired val mockMvc: MockMvc) {

    @MockitoBean
    lateinit var authService: AuthService

    private val body = """{"username":"octocat","password":"blue river under old bridge"}"""

    @Test
    fun signupSetsHardenedSessionCookie() {
        given(authService.signup(anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.any(Instant::class.java) ?: Instant.EPOCH))
            .willReturn(SignupResult.Created("token-value"))
        given(authService.passwordMinLength).willReturn(15)

        val result = mockMvc.post("/auth/signup") {
            header("Origin", "https://trendtaker.dev")
            contentType = MediaType.APPLICATION_JSON
            content = body
        }.andExpect {
            status { isCreated() }
            header { string("Cache-Control", "no-store") }
            jsonPath("$.username") { value("octocat") }
        }.andReturn()

        val cookie = result.response.getHeader("Set-Cookie")
        assertNotNull(cookie)
        assertTrue(cookie.startsWith("__Host-tt_session=token-value"))
        listOf("HttpOnly", "Secure", "SameSite=Lax", "Path=/").forEach { assertTrue(cookie.contains(it), "$it missing in $cookie") }
        assertTrue(!cookie.contains("Domain"))
    }

    @Test
    fun changingRequestsFromOtherSitesAreRejected() {
        mockMvc.post("/auth/login") {
            header("Origin", "https://evil.example")
            contentType = MediaType.APPLICATION_JSON
            content = body
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.error") { value("bad_origin") }
        }
        mockMvc.put("/me/saved") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"repos":["octo/app"]}"""
        }.andExpect { status { isForbidden() } }
        mockMvc.post("/me/saved/add") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"fullName":"octo/app"}"""
        }.andExpect { status { isForbidden() } }
        mockMvc.post("/me/saved/remove") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"fullName":"octo/app"}"""
        }.andExpect { status { isForbidden() } }
        mockMvc.post("/auth/password") {
            header("Origin", "https://evil.example")
            contentType = MediaType.APPLICATION_JSON
            content = """{"currentPassword":"a","newPassword":"b"}"""
        }.andExpect { status { isForbidden() } }
        mockMvc.delete("/me/sessions/1") {
            header("Origin", "https://evil.example")
        }.andExpect { status { isForbidden() } }
        mockMvc.post("/me/sessions/revoke-others").andExpect { status { isForbidden() } }

        verify(authService, never()).login(anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.any(Instant::class.java) ?: Instant.EPOCH)
    }

    @Test
    fun meWithoutCookieSaysLoggedOutAndIsNotCached() {
        given(authService.passwordMinLength).willReturn(15)

        mockMvc.get("/auth/me").andExpect {
            status { isOk() }
            header { string("Cache-Control", "no-store") }
            jsonPath("$.username") { doesNotExist() }
            jsonPath("$.passwordMinLength") { value(15) }
        }
    }

    @Test
    fun savedListNeedsLogin() {
        mockMvc.get("/me/saved") {
            cookie(Cookie(AuthController.COOKIE, "unknown"))
        }.andExpect {
            status { isUnauthorized() }
            header { string("Cache-Control", "no-store") }
        }
    }
}
