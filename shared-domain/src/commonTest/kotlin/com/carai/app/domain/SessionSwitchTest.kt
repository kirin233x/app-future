package com.carai.app.domain

import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.secure.InMemorySecureStore
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.auth.AuthInterceptor
import com.carai.app.domain.auth.TokenRefresher
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.SessionStore
import com.carai.app.domain.session.SessionTokens
import com.carai.app.domain.session.User
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 请求发出后换了登录：旧请求不能借用新登录的令牌，也不能影响新登录 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionSwitchTest {
    private val clock = FixedClock(Instant.parse("2026-12-27T00:00:00Z"))
    private val sessions = SessionManager(SessionStore(InMemorySecureStore(), InMemoryKeyValueStore()), clock)
    private val sent = mutableListOf<String?>()
    private var refreshed = 0

    private val client = HttpClient(
        MockHttpEngine().on(null, "/") { req ->
            sent += req.headers["Authorization"]
            delay(100)
            if (req.headers["Authorization"] == "Bearer a1") MockHttpEngine.json(401, "{}") else MockHttpEngine.json(200, "\"ok\"")
        },
        HttpConfig(),
        listOf(AuthInterceptor(sessions, clock, TokenRefresher(sessions) { refreshed++; delay(100); AppResult.Success(SessionTokens("a2", "r2")) })),
    )

    private fun login(token: String, user: String) = sessions.login(Session(token, "refresh-$token", user = User(user, user)))

    private fun switchBeforeThe401(next: () -> Unit) = runTest {
        login("a1", "A")
        val old = async { client.post<String>("https://x/order") }
        runCurrent()
        next()
        assertIs<AppError.Unauthorized>(old.await().errorOrNull())
        assertEquals(listOf<String?>("Bearer a1"), sent, "不能用新登录的令牌重发")
        assertEquals(0, refreshed)
        assertTrue(sessions.isLoggedIn, "新登录不受影响")
    }

    @Test
    fun oldRequestIsNotResentAsTheNewUser() = switchBeforeThe401 { sessions.logout(); login("b1", "B") }

    @Test
    fun loggingInAgainWithTheSameAccountAlsoEndsOldRequests() = switchBeforeThe401 { sessions.logout(); login("a9", "A") }

    /** 有的后端对同一设备返回相同的令牌 */
    @Test
    fun theSameTokenDoesNotMeanTheSameLogin() = switchBeforeThe401 { sessions.logout(); login("a1", "B") }

    @Test
    fun switchingWhileTheTokenIsBeingRenewed() = runTest {
        login("a1", "A")
        val old = async { client.post<String>("https://x/order") }
        testScheduler.advanceTimeBy(150)
        runCurrent()
        assertEquals(1, refreshed)
        login("b1", "B")
        assertIs<AppError.Unauthorized>(old.await().errorOrNull())
        assertEquals(listOf<String?>("Bearer a1"), sent)
        assertEquals("b1", sessions.token)
    }
}
