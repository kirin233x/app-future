package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.DateTimes
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.vehicle.BlockedBy
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.blocked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** 车的情况允不允许执行；用户确认期间情况变了，提交前要重新判断 */
class OperabilityTest {
    private val clock = FixedClock(DateTimes.fromMillis(1_800_000_000_000))
    private var driving = false
    private var battery = 60
    private var charging = false
    private val sent = mutableListOf<String>()
    private val backend = MockHttpEngine()
        .route(HttpMethod.GET, "/vehicles") { ok("""[{"vin":"V","name":"n","model":"m","features":["lock","window","sentry"],"upgrades":{"camp_mode":"9"}}]""") }
        .route(HttpMethod.GET, "/vehicles/V/status") {
            val now = clock.nowMillis()
            ok("""{"vin":"V","batteryPercent":$battery,"rangeKm":1,"odometerKm":1,"driving":$driving,"charging":$charging,"reported":{"motion":$now,"energy":$now}}""")
        }
        .route(HttpMethod.POST, "/vehicles/V/commands") { sent += "command"; ok("""{"id":"c"}""") }
        .route(HttpMethod.GET, "/vehicles/V/commands/c") { ok("""{"id":"c","state":"success"}""") }
    private val graph = AppGraph(CoreGraph.forTest(httpEngine = backend, clock = clock), AppConfig(useMockApi = false)).apply {
        sessionManager.login(Session("t", user = User("u", "n", "13800138000")))
    }
    private val vehicles = graph.vehicles

    private fun ok(data: String) = MockHttpEngine.json(200, """{"code":0,"data":$data}""")
    private fun blockedBy(command: ControlCommand) = vehicles.garage.value.current!!.blocked(command, vehicles.status.value, clock.nowMillis())?.by

    private suspend fun load() {
        vehicles.refresh()
        vehicles.refreshStatus()
    }

    @Test
    fun oneAnswerWithReason() = runTest {
        load()
        assertNull(blockedBy(ControlCommand.UNLOCK))
        assertEquals(BlockedBy.UNSUPPORTED, blockedBy(ControlCommand.TRUNK_OPEN))
        assertEquals(BlockedBy.NEEDS_UPDATE, blockedBy(ControlCommand.CAMP_MODE_ON))
        driving = true
        battery = 10
        load()
        assertEquals(BlockedBy.DRIVING, blockedBy(ControlCommand.UNLOCK))
        assertNull(blockedBy(ControlCommand.LOCK), "行驶中可以锁车")
        assertTrue("行驶中" in assertIs<AssistantReply.Failed>(graph.assistant["sentry_on"]!!.execute(FunctionCall("sentry_on"))).text)
        driving = false
        load()
        assertEquals(BlockedBy.LOW_BATTERY, blockedBy(ControlCommand.SENTRY_ON))
        assertNull(blockedBy(ControlCommand.SENTRY_OFF), "电量低也能关")
        charging = true
        load()
        assertNull(blockedBy(ControlCommand.SENTRY_ON))
        // 过期的「行驶中」不能一直拦着，由服务端判断
        driving = true
        load()
        clock.advanceMillis(3_600_000)
        assertNull(blockedBy(ControlCommand.UNLOCK))
    }

    @Test
    fun conditionIsCheckedAgainBeforeSending() = runTest {
        load()
        val order = vehicles.order(ControlCommand.UNLOCK).getOrNull()!!
        val approval = graph.approver.approve(order, "").getOrNull()!!
        // 确认时车况已经过期，车也开走了
        clock.advanceMillis(11 * 60_000L)
        driving = true
        assertTrue("行驶中" in vehicles.control(order, approval).errorOrNull()!!.userMessage)
        // 开锁之前刚推送来新的车况，同样要重新判断
        driving = false
        vehicles.refreshStatus()
        val again = vehicles.order(ControlCommand.UNLOCK).getOrNull()!!
        driving = true
        vehicles.refreshStatus()
        assertTrue("行驶中" in vehicles.control(again, graph.approver.approve(again, "").getOrNull()!!).errorOrNull()!!.userMessage)
        assertTrue(sent.isEmpty())
    }
}
