package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.storage.KvIds
import com.carai.app.core.time.SystemClock
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.vehicle.ControlCommand
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 操作进行中换了账号、换了车，或者从两个入口同时操作 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountSwitchTest {
    private val requests = mutableListOf<String>()
    private val backend = MockApi.install(MockHttpEngine(), SystemClock)

    /** 「方法 地址」里包含它的请求还没到服务器就停住，等 [release] */
    private var hold: String? = null
    private val release = CompletableDeferred<Unit>()

    private val graph = AppGraph(
        CoreGraph.forTest(httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest): HttpResponse {
                val name = "${request.method} ${request.url.substringAfter(".com")}"
                requests += name
                if (hold?.let { it in name } == true) release.await()
                return backend.execute(request)
            }
        }),
        AppConfig(useMockApi = false),
    ).apply { onAppStart(GuardPages("login", "agreement", "bind")) }

    private val vehicles get() = graph.vehicles
    private val vins get() = vehicles.garage.value.vehicles.map { it.vin }
    private val cached get() = graph.core.kv(KvIds.CACHE).keys().filter { "status:" in it }

    private suspend fun signIn(user: String) {
        graph.sessionManager.login(Session("mock-token-$user", user = User(user, user)))
        vehicles.refresh()
    }

    /** 请求停在半路时重新登录，再放行旧请求，新登录的数据不能被改动 */
    private fun lateResult(path: String, next: String, action: suspend () -> AppResult<*>) = runTest {
        signIn("u1")
        hold = path
        val old = async { action() }
        runCurrent()
        hold = null
        graph.sessionManager.logout()
        signIn(next)
        val garage = vehicles.garage.value
        val current = graph.core.kv(KvIds.SETTINGS).getString("current_vin")
        val sent = requests.size
        release.complete(Unit)
        old.await()
        assertEquals(garage, vehicles.garage.value)
        assertEquals(current, graph.core.kv(KvIds.SETTINGS).getString("current_vin"))
        assertNull(vehicles.status.value)
        assertTrue(cached.isEmpty(), "$cached")
        assertTrue(vehicles.running.value.isEmpty())
        assertEquals(sent, requests.size, "旧操作不能再用新登录的身份发请求：$requests")
    }

    @Test
    fun lateBindIsDropped() = lateResult("POST", "u2") { vehicles.bind("LCARA100000000009") }

    @Test
    fun lateUnbindIsDropped() = lateResult("DELETE", "u2") { vehicles.unbind(vins.first()) }

    @Test
    fun lateStatusIsDroppedAfterLoggingInAgain() = lateResult("/status", "u1") { vehicles.refreshStatus() }

    @Test
    fun lateCommandIsDropped() = lateResult("/commands", "u2") { vehicles.control(ControlCommand.LOCK) }

    @Test
    fun lateCommandResultIsDroppedAfterLoggingInAgain() = lateResult("/commands/", "u1") { vehicles.control(ControlCommand.LOCK) }

    @Test
    fun oneCommandPerCarAtATime() = runTest {
        signIn("u1")
        val both = listOf(async { vehicles.control(ControlCommand.LOCK) }, async { vehicles.control(ControlCommand.LOCK) }).awaitAll()
        assertEquals(1, both.count { it is AppResult.Success })
        assertIs<AppError.Validation>(both.firstNotNullOf { it.errorOrNull() })
        assertEquals(1, requests.count { it.startsWith("POST") })
    }

    /** Kuikly 页面和原生页面在两条线程上，两边可能同时点 */
    @Test
    fun manyThreadsStillSendOneCommand() = runTest {
        signIn("u1")
        hold = "/commands"
        withContext(Dispatchers.Default) {
            val all = List(200) { async { vehicles.control(ControlCommand.LOCK) } }
            while (all.count { it.isCompleted } < all.size - 1) yield()
            assertEquals(1, vehicles.running.value.size)
            assertEquals(1, requests.count { it.startsWith("POST") })
            all.first { it.isActive }.cancelAndJoin()
        }
        assertTrue(vehicles.running.value.isEmpty(), "取消也要释放")
    }

    @Test
    fun carsDoNotBlockEachOther() = runTest {
        signIn("u1")
        val first = vehicles.garage.value.current!!.vin
        val second = vehicles.bind("LCARA100000000009").getOrNull()!!.vin
        vehicles.select(first)
        hold = "/commands"
        val slow = async { vehicles.control(ControlCommand.LOCK) }
        runCurrent()
        hold = null
        vehicles.select(second)
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull())
        assertEquals(listOf(first), vehicles.running.value.map { it.vin }, "只释放自己的")
        release.complete(Unit)
        assertNotNull(slow.await().getOrNull())
        assertTrue(vehicles.running.value.isEmpty())
        assertEquals(second, vehicles.status.value!!.vin, "另一辆车的结果不能盖住当前车的车况")
    }

    /** 旧账号的「已读」晚到，不能减少新账号的未读数 */
    @Test
    fun lateReadReceiptIsDropped() = runTest {
        val messages = graph.message.messages
        signIn("u1")
        hold = "/messages/read"
        val old = async { messages.markAllRead() }
        runCurrent()
        graph.sessionManager.logout()
        signIn("u2")
        assertTrue(messages.refreshUnread().getOrNull()!! > 0)
        val unread = messages.unread.value
        release.complete(Unit)
        old.await()
        assertEquals(unread, messages.unread.value)
    }

    /** 旧登录的指令结束、取消时，不能把新登录里正在执行的同一条指令当成自己的清掉 */
    @Test
    fun finishedCommandOnlyReleasesItself() = runTest {
        signIn("u1")
        hold = "/commands"
        val old = launch { vehicles.control(ControlCommand.LOCK) }
        runCurrent()
        graph.sessionManager.logout()
        signIn("u1")
        val new = async { vehicles.control(ControlCommand.LOCK) }
        runCurrent()
        assertEquals(1, vehicles.running.value.size)
        old.cancelAndJoin()
        assertEquals(1, vehicles.running.value.size)
        release.complete(Unit)
        assertNotNull(new.await().getOrNull())
        assertTrue(vehicles.running.value.isEmpty())
    }
}
