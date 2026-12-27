package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.IDEMPOTENCY_KEY_HEADER
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.secure.InMemorySecureStore
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.storage.KvIds
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.session.Session
import com.carai.app.domain.support.FaultyBackend
import com.carai.app.domain.session.User
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.isCommandUnknown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 查到的结果必须是「这一次操作」的：别的入口、别的参数、别的车、别的登录的结果都不能拿来用 */
@OptIn(ExperimentalCoroutinesApi::class)
class CommandOperationTest {
    private val clock = FixedClock(Instant.parse("2026-12-27T00:00:00Z"))
    private val backend = FaultyBackend()
    private val disk = InMemoryKeyValueStoreFactory()
    private val secure = InMemorySecureStore()
    private fun newGraph() = AppGraph(CoreGraph.forTest(clock = clock, httpEngine = backend, kvFactory = disk, secureStore = secure), AppConfig(useMockApi = false))
    private val graph = newGraph()
    private val vehicles = graph.vehicles

    /** 每次下发用的幂等键 */
    private val keys = mutableListOf<String>()
    private fun posts() = backend.requests.count { it.startsWith("POST") && it.endsWith("/commands") }
    private fun answer(state: String, times: Int = Int.MAX_VALUE) =
        backend.reply("/commands/", 200, """{"code":0,"data":{"id":"x","state":"$state","message":"车门没关好"}}""", times)
    private suspend fun signIn(user: String = "u1") {
        graph.sessionManager.login(Session("mock-token-$user", user = User(user, user)))
        vehicles.refresh()
    }
    private fun test(block: suspend TestScope.() -> Unit) = runTest {
        backend.onRequest = { r -> r.headers[IDEMPOTENCY_KEY_HEADER]?.let { if (r.url.endsWith("/commands")) keys += it } }
        signIn()
        block()
    }

    /** 下发一条，等到「结果未知」 */
    private suspend fun unknown(command: ControlCommand, temperature: Double? = null) = run {
        val pending = answer("pending")
        val order = vehicles.order(command, temperature).getOrNull()!!
        assertTrue(vehicles.control(order).errorOrNull()!!.isCommandUnknown)
        pending()
        order
    }

    @Test
    fun resultSettledFromAnotherEntranceIsStillTheRealResult() = test {
        val order = unknown(ControlCommand.LOCK)
        // 助手那边查到上一次失败了，于是重新发了一条，成功
        answer("failed", times = 1)
        assertTrue("成功" in graph.assistant["vehicle_lock"]!!.execute(FunctionCall("vehicle_lock")).text)
        assertEquals(2, posts())
        // 原来的页面问的是第一条：它失败了，不能因为第二条成功、或者记录没了就说成功
        repeat(3) { assertEquals("车门没关好", vehicles.checkResult(order).errorOrNull()?.userMessage) }
    }

    @Test
    fun repeatedAndConcurrentChecksAgree() = test {
        val order = unknown(ControlCommand.LOCK)
        answer("failed")
        val all = withContext(Dispatchers.Default) { List(50) { async { vehicles.checkResult(order) } }.awaitAll() }
        assertEquals(setOf<String?>("车门没关好"), all.map { it.errorOrNull()?.userMessage }.toSet())
        assertEquals(1, posts())
    }

    @Test
    fun failedQueryStaysUnknown() = test {
        val order = unknown(ControlCommand.LOCK)
        val stop = backend.fail("/commands/")
        repeat(2) { assertTrue(vehicles.checkResult(order).errorOrNull()!!.isCommandUnknown) }
        stop()
        answer("success")
        assertNotNull(vehicles.checkResult(order).getOrNull())
    }

    @Test
    fun forgottenResultIsUnknownNotSuccess() = test {
        val order = unknown(ControlCommand.LOCK)
        val stop = answer("failed")
        assertEquals("车门没关好", vehicles.checkResult(order).errorOrNull()?.userMessage)
        stop()
        clock.advanceMillis(11 * 60_000)
        assertTrue(vehicles.checkResult(order).errorOrNull()!!.isCommandUnknown, "过了保留期限")

        val old = unknown(ControlCommand.LOCK).also { answer("failed", times = 1); vehicles.checkResult(it) }
        repeat(60) { assertNotNull(vehicles.control(ControlCommand.FIND).getOrNull()) }
        assertTrue(vehicles.checkResult(old).errorOrNull()!!.isCommandUnknown, "超过容量")
        assertTrue(vehicles.checkResult(vehicles.order(ControlCommand.LOCK).getOrNull()!!).errorOrNull()!!.isCommandUnknown, "从来没发过")
    }

    @Test
    fun oldLoginResultIsIsolated() = test {
        val order = unknown(ControlCommand.LOCK)
        graph.sessionManager.logout()
        assertTrue(graph.core.kv(KvIds.SETTINGS).let { kv -> kv.keys().none { "LOCK" in kv.getString(it).orEmpty().uppercase() } }, "退出后不留记录")
        signIn("u2")
        answer("success")
        assertIs<AppError.Unauthorized>(vehicles.checkResult(order).errorOrNull())
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull())
        assertEquals(2, posts(), "新登录的操作不受旧登录影响")
    }

    @Test
    fun carsHaveTheirOwnResults() = test {
        val first = unknown(ControlCommand.LOCK)
        vehicles.bind("LCARA100000000009")
        val second = unknown(ControlCommand.LOCK)
        val stop = backend.reply("${first.vin}/commands/", 200, """{"code":0,"data":{"id":"x","state":"failed","message":"车门没关好"}}""")
        answer("pending")
        assertEquals("车门没关好", vehicles.checkResult(first).errorOrNull()?.userMessage)
        assertTrue(vehicles.checkResult(second).errorOrNull()!!.isCommandUnknown)
        stop()
        assertEquals(second.vin, vehicles.garage.value.current!!.vin)
        assertEquals("车门没关好", vehicles.checkResult(first).errorOrNull()?.userMessage)
    }

    /** App 被系统结束后再打开：全部对象重新创建，只剩手机上存的 */
    private suspend fun restarted() = newGraph().vehicles.also { it.refresh() }

    @Test
    fun unsettledCommandSurvivesProcessDeath() = test {
        // 这次运行里是第二次登录，重启后又从第一次数起
        signIn()
        unknown(ControlCommand.LOCK)
        val pending = answer("pending")
        assertTrue(restarted().control(ControlCommand.LOCK).errorOrNull()!!.isCommandUnknown)
        assertEquals(1, posts(), "重启后也不能盲目重发")
        pending()
        val done = answer("success")
        assertNotNull(restarted().control(ControlCommand.LOCK).getOrNull())
        assertEquals(1, posts(), "上一次成功了，不用再发")
        done()
        assertNotNull(restarted().control(ControlCommand.LOCK).getOrNull())
        assertEquals(2, posts(), "已经有结果，可以正常再发")
    }

    @Test
    fun differentTemperatureNeverReusesTheOldResult() = test {
        val first = unknown(ControlCommand.AC_ON, 22.0)
        // 还不知道 22 度有没有执行：26 度不发，也不能说成是它的结果
        val pending = answer("pending")
        val second = vehicles.order(ControlCommand.AC_ON, 26.0).getOrNull()!!
        val blocked = vehicles.control(second).errorOrNull()!!
        assertFalse(blocked.isCommandUnknown, "这条没有发出去，是确定的")
        assertTrue("没有发送" in blocked.userMessage, blocked.userMessage)
        assertEquals(1, posts())
        pending()
        answer("success", times = 1)
        assertNotNull(vehicles.checkResult(first).getOrNull())
        assertTrue(vehicles.checkResult(second).errorOrNull()!!.isCommandUnknown, "26 度没有成功过")

        val third = unknown(ControlCommand.AC_ON, 22.0)
        answer("success", times = 1)
        assertEquals(26.0, vehicles.control(ControlCommand.AC_ON, 26.0).getOrNull()?.acTargetCelsius, "22 度成功了，26 度照样要发")
        assertEquals(3, posts())
        assertNotNull(vehicles.checkResult(third).getOrNull())
        assertEquals(3, keys.toSet().size, "每次操作一个幂等键")
    }

    /** 开空调（未知）→ 关空调 → 又开：第一次「开」成功过，不代表现在是开着的 */
    @Test
    fun resultIsNotReusedAfterTheOppositeCommand() = test {
        unknown(ControlCommand.AC_ON)
        val pending = answer("pending", times = 1)
        assertNotNull(vehicles.control(ControlCommand.AC_OFF).getOrNull(), "反过来的操作不是重发，可以执行")
        pending()
        assertEquals(2, posts())
        answer("success", times = 1)
        assertTrue(vehicles.control(ControlCommand.AC_ON).getOrNull()!!.acOn)
        assertEquals(3, posts())
    }

    @Test
    fun oldSuccessDoesNotAnswerALaterTap() = test {
        unknown(ControlCommand.LOCK)
        clock.advanceMillis(3 * 60_000)
        answer("success", times = 1)
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull())
        assertEquals(2, posts(), "三分钟前锁过，现在可能又开了")
    }

    /** 同一件东西不能同时往两个方向控制 */
    @Test
    fun oppositeCommandsDoNotOverlap() = test {
        val gate = backend.holdRequest("/commands")
        val on = async { vehicles.control(ControlCommand.AC_ON) }
        runCurrent()
        assertIs<AppError.Validation>(vehicles.control(ControlCommand.AC_OFF).errorOrNull())
        gate.release()
        assertNotNull(on.await().getOrNull())
        assertEquals(1, posts())
    }

    @Test
    fun oneOperationRunsOnceAndRetriesKeepTheKey() = test {
        backend.loseReply("POST", times = 2)
        val order = vehicles.order(ControlCommand.LOCK).getOrNull()!!
        assertNotNull(vehicles.control(order).getOrNull())
        assertEquals(3, keys.size, "网络层重试了两次")
        assertEquals(1, keys.toSet().size)
        assertNotNull(vehicles.control(order).getOrNull(), "同一次操作又提交一遍，给它自己的结果")
        assertEquals(3, posts())
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull())
        assertEquals(2, keys.toSet().size, "用户又点了一次是新的操作")
    }

    /** 服务端受理过，后来查不到了（记录被清理）：不能当成「没有收到」 */
    @Test
    fun acceptedThenMissingIsUnknown() = test {
        val order = unknown(ControlCommand.LOCK)
        backend.reply("/commands/", 200, """{"code":40401,"message":"指令不存在"}""")
        assertTrue(vehicles.checkResult(order).errorOrNull()!!.isCommandUnknown)
        assertTrue(vehicles.control(ControlCommand.LOCK) is AppResult.Failure)
        assertEquals(1, posts())
    }
}
