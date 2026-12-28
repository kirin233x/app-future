package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.secure.InMemorySecureStore
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.session.LogoutReason
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthTest {
    private val kvFactory = InMemoryKeyValueStoreFactory()
    private val secure = InMemorySecureStore()
    private val clock = FixedClock(Instant.parse("2026-12-10T00:00:00Z"))
    private fun graph() = AppGraph(CoreGraph.forTest(kvFactory = kvFactory, clock = clock, httpEngine = MockHttpEngine(), secureStore = secure), AppConfig(useMockApi = true))

    @Test
    fun loginPersistsSessionAndInjectsToken() = runTest {
        val g = graph()
        assertIs<AppError.Validation>(g.login("123", MockApi.MOCK_SMS_CODE).errorOrNull())
        assertIs<AppError.Business>(g.login("13812345678", "000000").errorOrNull())
        assertFalse(g.sessionManager.isLoggedIn)

        assertTrue(g.login("13812345678", MockApi.MOCK_SMS_CODE) is AppResult.Success)
        assertEquals("u_5678", g.sessionManager.state.value?.user?.id)

        // 新进程：从 KV 恢复
        val g2 = graph()
        assertTrue(g2.sessionManager.isLoggedIn)
        assertEquals("车主", (g2.authRepository.profile() as AppResult.Success).value.nickname)

        // 过期
        clock.advanceMillis(8L * 24 * 3600 * 1000)
        assertFalse(g2.sessionManager.isLoggedIn)
        assertNull(graph().sessionManager.state.value)
    }

    @Test
    fun loginCodeCanBeSent() = runTest {
        assertNull(graph().sendSmsCode("13812345678").errorOrNull())
    }

    @Test
    fun unauthorizedLogsOut() = runTest {
        val g = graph()
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        val engine = MockHttpEngine().on(null, "/") { MockHttpEngine.json(401, "{}") }
        val client = com.carai.app.core.net.HttpClient(engine, interceptors = listOf(com.carai.app.domain.auth.AuthInterceptor(g.sessionManager, clock)))
        assertIs<AppError.Unauthorized>(client.get<String>("https://x/any").errorOrNull())
        assertFalse(g.sessionManager.isLoggedIn)
        assertEquals(LogoutReason.UNAUTHORIZED, g.sessionManager.lastLogoutReason.value)
    }

    @Test
    fun settingsPersist() {
        val g = graph()
        g.settings.setOnlineMode(true)
        assertEquals(1, g.settings.recordLaunch())
        val g2 = graph()
        assertTrue(g2.settings.onlineMode.value)
        assertEquals(2, g2.settings.recordLaunch())
    }
}
