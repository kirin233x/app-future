package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.lifecycle.AppLifecycle
import com.carai.app.core.log.Log
import com.carai.app.core.log.MemoryLogSink
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.NetworkMonitor
import com.carai.app.core.net.socket.FakeSocketEngine
import com.carai.app.core.net.socket.SocketClient
import com.carai.app.core.net.socket.SocketEvent
import com.carai.app.core.net.socket.SocketRequest
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.secure.InMemorySecureStore
import com.carai.app.core.secure.InstallAwareSecureStore
import com.carai.app.core.secure.SecureStore
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.storage.KvIds
import com.carai.app.core.storage.putObject
import com.carai.app.core.startup.LaunchReason
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.auth.AuthInterceptor
import com.carai.app.domain.auth.TokenRefresher
import com.carai.app.domain.config.Flags
import com.carai.app.domain.push.PushRegistrar
import com.carai.app.domain.realtime.RealtimeDispatcher
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.SessionStore
import com.carai.app.domain.session.SessionTokens
import com.carai.app.domain.session.User
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 令牌存储与换新、推送登记、实时消息 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionSecurityTest {
    private val clock = FixedClock(Instant.parse("2026-12-10T00:00:00Z"))
    private val kvs = InMemoryKeyValueStoreFactory()
    private val secure = InMemorySecureStore()
    private val now get() = clock.nowMillis()
    private fun session(token: String = "a1", refresh: String = "r1", ttl: Long = 3_600_000) =
        Session(token, refresh, now + ttl, User("u1", "车主"), now + 7 * 24 * 3_600_000L)

    private fun manager() = SessionManager(SessionStore(secure, kvs.open(KvIds.SESSION)), clock)

    @Test
    fun migratesFromKvAndKeepsTokenOutOfIt() {
        val kv = kvs.open(KvIds.SESSION)
        kv.putObject("session", session())
        assertEquals("a1", manager().token)
        assertNull(kv.getString("session"))
        assertTrue("a1" in secure.data.getValue("session"))
        assertEquals("a1", manager().token)
    }

    private fun assertNoTokenInKv() = kvs.open(KvIds.SESSION).let { kv -> assertTrue(kv.keys().none { "a1" in kv.getString(it).orEmpty() }, "令牌不能明文落盘") }

    @Test
    fun brokenKeystoreKeepsTheSessionInMemoryOnly() {
        secure.broken = true
        val s = manager()
        assertTrue(s.savedOnDevice.value)
        s.login(session())
        assertEquals("a1", s.token, "这次照常使用")
        assertFalse(s.savedOnDevice.value, "要能告诉用户下次得重新登录")
        assertNoTokenInKv()
        assertFalse(manager().isLoggedIn, "重启后要重新登录")

        secure.broken = false
        s.login(session())
        assertTrue(s.savedOnDevice.value)
        assertEquals("a1", manager().token)
    }

    /** 旧版本的明文登录态搬不进安全存储时也要删掉 */
    @Test
    fun failedMigrationStillRemovesTheOldToken() {
        kvs.open(KvIds.SESSION).putObject("session", session())
        secure.broken = true
        val s = manager()
        assertEquals("a1", s.token)
        assertFalse(s.savedOnDevice.value)
        assertNoTokenInKv()
        assertFalse(manager().isLoggedIn)
    }

    /** 密钥库连删除都失败时，重启不能恢复已经退出、或被新登录替换掉的会话 */
    @Test
    fun endedSessionsNeverComeBackAfterRestart() {
        var writable = true
        val stuck = object : SecureStore by secure {
            override fun put(key: String, value: String) = writable && secure.put(key, value)
            override fun remove(key: String) = Unit
        }
        fun open() = SessionManager(SessionStore(stuck, kvs.open(KvIds.SESSION)), clock)
        open().run { login(session()); logout() }
        assertTrue("session" in secure.data)
        assertNull(open().current)

        open().login(session())
        assertEquals("a1", open().token, "存储恢复正常后可以再次保存")
        writable = false
        open().login(session(token = "b1"))
        assertNull(open().current, "没存下来的新登录不能变回旧登录")
    }

    @Test
    fun damagedRecordMeansLoginAgainAndIsNotLogged() {
        secure.data["session"] = """{"token":"a1","user":"""
        val memory = MemoryLogSink()
        val before = Log.sinks
        Log.sinks = listOf(memory)
        try {
            assertNull(manager().current)
            manager().login(session()); manager().logout()
        } finally { Log.sinks = before }
        assertTrue(memory.entries().isNotEmpty() && memory.entries().none { "a1" in it.toString() || "r1" in it.toString() })
    }

    /** 两条线程反复续期、退出、登录，停下来之后内存和存下来的一样 */
    @Test
    fun concurrentChangesEndUpConsistent() = runTest {
        val disk = MutableStateFlow<String?>(null)
        val safe = object : SecureStore {
            override fun get(key: String) = disk.value
            override fun put(key: String, value: String): Boolean { disk.value = value; return true }
            override fun remove(key: String) { disk.value = null }
            override fun clear() { disk.value = null }
        }
        fun open() = SessionManager(SessionStore(safe, kvs.open(KvIds.SESSION)), clock)
        val s = open()
        withContext(Dispatchers.Default) {
            repeat(300) { round ->
                s.login(session(token = "t$round"))
                val from = s.current!!
                listOf(
                    async { s.renew(from, SessionTokens("n$round", "r$round")) },
                    async { if (round % 3 != 0) s.logout() },
                    async { if (round % 3 == 2) s.login(session(token = "x$round")) },
                ).awaitAll()
                assertEquals(s.current?.token, open().current?.token, "第 $round 轮")
            }
        }
    }

    /** 续期的结果和退出登录前后脚到达：内存和存下来的必须一致 */
    @Test
    fun renewAndLogoutLeaveTheSameStateInMemoryAndOnDisk() {
        val s = manager().apply { login(session()) }
        val from = s.current!!
        s.logout()
        assertNull(s.renew(from, SessionTokens("a2", "r2")))
        assertNull(manager().current)
        s.login(session())
        assertNull(s.renew(from, SessionTokens("a2", "r2")), "同一账号重新登录后，之前的续期结果作废")
        assertNull(s.updateUser(from.loginId) { it.copy(nickname = "旧") })
        assertEquals("a1", manager().token)
        val now = s.current!!
        assertEquals(now.loginId, s.renew(now, SessionTokens("a3", "r3"))!!.loginId, "续期不算重新登录")
        assertEquals("a3", manager().token)
    }

    @Test
    fun reinstallClearsKeychain() {
        secure.data["session"] = "old"
        val marker = kvs.open("mark")
        assertNull(InstallAwareSecureStore(secure, marker).get("session"))
        InstallAwareSecureStore(secure, marker).put("session", "new")
        assertEquals("new", InstallAwareSecureStore(secure, marker).get("session"))
    }

    private class Backend(val sessions: SessionManager, clock: FixedClock, private val onRefresh: suspend (String) -> AppResult<SessionTokens>) {
        var valid = "a2"
        var refreshed = 0
        val seen = mutableListOf<String?>()
        val engine = MockHttpEngine().on(null, "/") { req ->
            val token = req.headers["Authorization"]
            seen += token
            if (token == "Bearer $valid") MockHttpEngine.json(200, "\"ok\"") else MockHttpEngine.json(401, "{}")
        }
        val client = HttpClient(engine, HttpConfig(), listOf(AuthInterceptor(sessions, clock, TokenRefresher(sessions) { refreshed++; onRefresh(it) })))
    }

    @Test
    fun concurrent401RefreshesOnceAndRetries() = runTest {
        val s = manager().apply { login(session()) }
        val b = Backend(s, clock) { delay(100); AppResult.Success(SessionTokens("a2", "r2", now + 3_600_000)) }
        val results = List(5) { i -> async { b.client.get<String>("https://x/p$i") } }.awaitAll()
        assertTrue(results.all { it is AppResult.Success })
        assertEquals(1, b.refreshed)
        assertEquals("a2", s.token)
        assertEquals("r2", s.current?.refreshToken)
    }

    /** 401 分批到达：有的在换新期间，有的换完很久才收到旧令牌的 401，都不能再触发一次换新 */
    @Test
    fun stragglers401NeverRefreshAgain() = runTest {
        val s = manager().apply { login(session()) }
        var refreshed = 0
        val engine = MockHttpEngine().on(null, "/") { req ->
            val stale = req.headers["Authorization"] == "Bearer a1"
            // 第 n 个请求 n*50ms 后才返回：换新在 50~150ms 之间进行
            if (stale) delay(req.url.substringAfterLast('p').toLong() * 50)
            if (stale) MockHttpEngine.json(401, "{}") else MockHttpEngine.json(200, "\"ok\"")
        }
        val refresher = TokenRefresher(s) { refreshed++; delay(100); AppResult.Success(SessionTokens("a2", "r2", now + 3_600_000)) }
        val client = HttpClient(engine, HttpConfig(), listOf(AuthInterceptor(s, clock, refresher)))
        val results = (1..50).map { i -> async { client.get<String>("https://x/p$i") } }.awaitAll()
        assertTrue(results.all { it is AppResult.Success })
        assertEquals(1, refreshed)
    }

    @Test
    fun closingThePageThatStartedTheRefreshDoesNotBreakOthers() = runTest {
        val s = manager().apply { login(session()) }
        val b = Backend(s, clock) { delay(100); AppResult.Success(SessionTokens("a2", "r2", now + 3_600_000)) }
        val first = launch { b.client.get<String>("https://x/p1") }
        runCurrent()
        val other = async { b.client.get<String>("https://x/p2") }
        runCurrent()
        first.cancel()
        assertIs<AppResult.Success<String>>(other.await())
        assertEquals(1, b.refreshed)
    }

    @Test
    fun rejectedRefreshIsTriedOnceForAllRequests() = runTest {
        val s = manager().apply { login(session()) }
        val b = Backend(s, clock) { delay(100); AppResult.Failure(AppError.Business(40101, "expired")) }
        val results = List(10) { i -> async { b.client.get<String>("https://x/p$i") } }.awaitAll()
        assertTrue(results.all { it.errorOrNull() is AppError.Unauthorized })
        assertEquals(1, b.refreshed)
        assertFalse(s.isLoggedIn)
    }

    @Test
    fun tokenOnlyGoesToBusinessHost() = runTest {
        val s = manager().apply { login(session()) }
        val engine = MockHttpEngine().on(null, "/") { MockHttpEngine.json(401, "{}") }
        val client = HttpClient(engine, HttpConfig(), listOf(AuthInterceptor(s, clock) { it.startsWith("https://api.x/") }))
        client.download("https://cdn.x/a.png", "/tmp/a")
        assertNull(engine.requests.single().headers["Authorization"])
        assertTrue(s.isLoggedIn)
    }

    @Test
    fun refreshesBeforeSendingWhenAboutToExpire() = runTest {
        val s = manager().apply { login(session(ttl = 1_000)) }
        clock.advanceMillis(10_000)
        assertTrue(s.isLoggedIn)
        val b = Backend(s, clock) { AppResult.Success(SessionTokens("a2", expiresAtMillis = now + 3_600_000)) }
        assertIs<AppResult.Success<String>>(b.client.get<String>("https://x/p"))
        assertEquals(listOf<String?>("Bearer a2"), b.seen)
        assertEquals("r1", s.current?.refreshToken)
    }

    @Test
    fun rejectedRefreshLogsOutButNetworkErrorDoesNot() = runTest {
        val s = manager().apply { login(session()) }
        val offline = Backend(s, clock) { AppResult.Failure(AppError.Network("x")) }
        assertIs<AppError.Unauthorized>(offline.client.get<String>("https://x/p").errorOrNull())
        assertTrue(s.isLoggedIn)
        val rejected = Backend(s, clock) { AppResult.Failure(AppError.Business(40101, "expired")) }
        assertIs<AppError.Unauthorized>(rejected.client.get<String>("https://x/p").errorOrNull())
        assertFalse(s.isLoggedIn)
    }

    @Test
    fun logoutDuringRefreshIsNotUndone() = runTest {
        val s = manager().apply { login(session()) }
        val b = Backend(s, clock) { s.logout(); AppResult.Success(SessionTokens("a2", "r2")) }
        b.client.get<String>("https://x/p")
        assertFalse(s.isLoggedIn)
        assertNull(manager().current)
    }

    @Test
    fun remoteConfigUpdateAndPushAfterPrivacyOnly() = runTest {
        val binds = mutableListOf<String?>()
        val g = AppGraph(CoreGraph.forTest(kvFactory = kvs, clock = clock, httpEngine = MockHttpEngine()), AppConfig(useMockApi = true))
        g.registerStartupTasks()
        val job = launch { g.core.startup.start(this); g.core.startup.launch(LaunchReason.PUSH); g.core.startup.launch(LaunchReason.NORMAL); g.core.startup.onPageShown() }
        runCurrent()
        assertEquals("", g.remoteConfig[Flags.UPDATE].latest)
        g.agreements.accept(Agreements.PRIVACY)
        advanceTimeBy(2_000)
        assertEquals("0.1.0", g.remoteConfig[Flags.UPDATE].latest)
        assertNotNull(g.core.notifications.token.value)
        job.cancel()

        // 令牌登记跟随登录态
        val s = manager()
        val engine = MockHttpEngine().on(null, "/push/bind") { binds += it.headers["Authorization"]; MockHttpEngine.json(200, """{"code":0,"data":true}""") }
        val reg = launch { PushRegistrar(g.core.notifications, s, HttpClient(engine, HttpConfig(baseUrlProvider = { "https://x" }), listOf(AuthInterceptor(s, clock)))).run() }
        runCurrent()
        s.login(session()); runCurrent()
        s.login(session(token = "a3")); runCurrent()
        s.logout(); runCurrent()
        assertEquals(listOf(null, "Bearer a1", null), binds)
        reg.cancel()
    }

    @Test
    fun realtimeRefreshesOnConnectAndMessage() = runTest {
        val engine = FakeSocketEngine()
        val client = SocketClient(engine, flowOf("u1"), AppLifecycle(clock), NetworkMonitor()) { SocketRequest("wss://x") }
        var refreshed = 0
        val job = launch { launch { RealtimeDispatcher(client) { refreshed++ }.run() }; client.start(this) }
        runCurrent()
        assertEquals(1, refreshed)
        engine.last.emit(SocketEvent.Text("""{"type":"vehicle_status"}"""))
        engine.last.emit(SocketEvent.Text("not json"))
        runCurrent()
        assertEquals(2, refreshed)
        job.cancel()
    }
}
