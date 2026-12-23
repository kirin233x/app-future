package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.env.EnvIds
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.router.RecordingNavigator
import com.carai.app.core.router.RouteMeta
import com.carai.app.core.tracker.MemoryTrackerProvider
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.session.LogoutReason
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppGraphTest {
    @Test
    fun envSwitchChangesBaseUrlAndLogsOut() = runTest {
        val engine = MockHttpEngine().on(HttpMethod.GET, "/ping") { MockHttpEngine.text(200, "ok") }
        val g = AppGraph(CoreGraph.forTest(httpEngine = engine), AppConfig(useMockApi = false, debug = true))
        g.login // 触发 lazy
        assertTrue(g.env.switchable)
        g.apiClient.requestText(HttpMethod.GET, "/ping")
        assertTrue(engine.requests.last().url.startsWith("https://api.example.com"))

        val mock = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))
        mock.login("13812345678", MockApi.MOCK_SMS_CODE)
        assertTrue(mock.sessionManager.isLoggedIn)
        mock.env.switchTo(EnvIds.PRE)
        assertFalse(mock.sessionManager.isLoggedIn)
        assertEquals(LogoutReason.ENV_CHANGED, mock.sessionManager.lastLogoutReason.value)

        g.env.switchTo(EnvIds.MIRROR)
        g.apiClient.requestText(HttpMethod.GET, "/ping")
        assertTrue(engine.requests.last().url.startsWith("https://mirror-api.example.com"))
    }

    @Test
    fun releaseBuildCannotSwitchEnv() {
        val g = AppGraph(CoreGraph.forTest(), AppConfig(debug = false))
        assertFalse(g.env.switchTo(EnvIds.PRE))
        assertTrue(g.env.isProd)
    }

    @Test
    fun loginRequiredRoutesRedirectAndTrackerGetsUserId() = runTest {
        val nav = RecordingNavigator()
        val mem = MemoryTrackerProvider()
        val g = AppGraph(CoreGraph.forTest(navigator = nav, trackerProvider = mem), AppConfig(useMockApi = true))
        g.core.router.register(RouteMeta("order", requires = setOf(LoginRequired)))
        g.onAppStart(GuardPages("login", "agreement", "bind"))
        g.agreements.accept(Agreements.PRIVACY)
        g.core.router.push("order", mapOf("id" to 1))
        assertEquals("login", nav.opened.last().page)
        assertEquals("order", nav.opened.last().params["redirect"])

        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        assertEquals("u_5678", mem.userId)
        g.core.router.push("order")
        assertEquals("order", nav.opened.last().page)
    }
}
