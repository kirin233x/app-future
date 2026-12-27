package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.support.FaultyBackend
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.Freshness
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.freshness
import com.carai.app.domain.vehicle.isCommandUnknown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/** 指令发出去以后：受理、成功、失败、结果未知；结果没弄清楚之前不重发 */
@OptIn(ExperimentalCoroutinesApi::class)
class CommandLifecycleTest {
    private val backend = FaultyBackend()
    private val graph = AppGraph(CoreGraph.forTest(httpEngine = backend), AppConfig(useMockApi = false))
    private val vehicles = graph.vehicles

    /** 服务端真正执行过的指令数（重试的同一条只算一次） */
    private suspend fun executed() = vehicles.commandRecords(null, 50).getOrNull()!!.items.count { !it.id.startsWith("h") }
    private fun posts() = backend.requests.count { it.startsWith("POST") && it.endsWith("/commands") }

    private fun test(block: suspend TestScope.() -> Unit) = runTest {
        graph.sessionManager.login(Session("mock-token-u1", user = User("u1", "u1")))
        vehicles.refresh()
        vehicles.refreshStatus()
        block()
    }

    @Test
    fun lostReplyIsLookedUpInsteadOfResent() = test {
        backend.loseReply("POST", times = 3)
        assertNotNull(vehicles.control(ControlCommand.AC_ON).getOrNull(), "回复丢了，但查得到结果")
        assertEquals(1, executed(), "网络层重试了几次，服务端也只执行一次")
    }

    /** 没有送到是真的失败，可以直接再点 */
    @Test
    fun undeliveredCommandFails() = test {
        val stop = backend.fail("POST")
        assertIs<AppError.Network>(vehicles.control(ControlCommand.AC_ON).errorOrNull())
        stop()
        assertNotNull(vehicles.control(ControlCommand.AC_ON).getOrNull())
        assertEquals(1, executed())
    }

    @Test
    fun timeoutIsUnknownAndNeverResentBlindly() = test {
        val pending = backend.reply("/commands/", 200, """{"code":0,"data":{"id":"x"}}""")
        val order = vehicles.order(ControlCommand.LOCK).getOrNull()!!
        val error = vehicles.control(order).errorOrNull()!!
        assertTrue(error.isCommandUnknown, "$error")
        assertTrue(vehicles.running.value.isEmpty())
        assertFalse("失败" in error.userMessage)

        // 用户又点了一次，也问了助手：都只查，不发
        assertTrue(vehicles.control(order).errorOrNull()!!.isCommandUnknown)
        assertTrue("还不确定" in graph.assistant["vehicle_lock"]!!.execute(FunctionCall("vehicle_lock")).text)
        assertTrue(vehicles.checkResult(order).errorOrNull()!!.isCommandUnknown)
        assertEquals(1, posts())

        pending()
        while (vehicles.checkResult(order) !is AppResult.Success) Unit
        assertEquals(1, posts())
        assertNotNull(vehicles.control(order).getOrNull())
        assertEquals(1, posts(), "同一次操作不会执行两遍")
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull())
        assertEquals(2, posts(), "有了结果以后可以正常再发")
    }

    @Test
    fun offlineWhilePollingIsNotAFailure() = test {
        backend.fail("/commands/", times = 3)
        assertNotNull(vehicles.control(ControlCommand.AC_ON).getOrNull())
        // 指令成功，只是刷新车况失败：仍然是成功，但不能继续显示原来的车况
        backend.fail("/status")
        assertNotNull(vehicles.control(ControlCommand.AC_OFF).getOrNull())
        val s = vehicles.status.value!!
        assertEquals(Freshness.UNKNOWN to Freshness.LIVE, s.freshness(StatusPart.CLIMATE, graph.clock.nowMillis()) to s.freshness(StatusPart.ENERGY, graph.clock.nowMillis()))
    }

    /** 指令成功、车况还没刷新时，按钮显示的还是旧状态：这时放开，用户会以为没成功又点一次 */
    @Test
    fun buttonStaysBusyUntilTheStatusIsUpToDate() = test {
        val shown = mutableListOf<Pair<Boolean, Boolean>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vehicles.running.collect { shown += it.isNotEmpty() to vehicles.status.value!!.acOn }
        }
        assertNotNull(vehicles.control(ControlCommand.AC_ON).getOrNull())
        assertEquals(listOf(false to false, true to false, false to true), shown)
        // 刷新失败也要放开，车况已经改成「不知道」
        backend.fail("/status")
        assertNotNull(vehicles.control(ControlCommand.AC_OFF).getOrNull())
        assertTrue(vehicles.running.value.isEmpty())
    }

    /** 等结果时关掉页面，再进来点同一个按钮 */
    @Test
    fun leavingThePageKeepsTrackOfTheCommand() = test {
        val pending = backend.reply("/commands/", 200, """{"code":0,"data":{"id":"x"}}""")
        val page = launch { vehicles.control(ControlCommand.LOCK) }
        advanceTimeBy(5_000)
        page.cancelAndJoin()
        assertTrue(vehicles.control(ControlCommand.LOCK).errorOrNull()!!.isCommandUnknown)
        assertEquals(1, posts())
        pending()
    }

    /** 服务端明确拒绝、车执行失败：都是失败，马上可以再试 */
    @Test
    fun definiteFailuresCanBeRetried() = test {
        backend.reply("POST", 200, """{"code":40901,"message":"车辆忙"}""", times = 1)
        assertEquals("车辆忙", vehicles.control(ControlCommand.LOCK).errorOrNull()!!.userMessage)
        backend.reply("/commands/", 200, """{"code":0,"data":{"id":"x","state":"failed","message":"车门没关好"}}""", times = 1)
        assertEquals("车门没关好", vehicles.control(ControlCommand.LOCK).errorOrNull()!!.userMessage)
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull())
        assertEquals(3, posts())
    }
}
