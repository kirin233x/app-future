package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.DateTimes
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.vehicle.Freshness
import com.carai.app.domain.vehicle.StatusAlert
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.alerts
import com.carai.app.domain.vehicle.freshness
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** 一份车况里，每一块可能是实时的、过期的、没报过的 */
class StatusFreshnessTest {
    private val hour = 3_600_000L
    private var reported = ""
    private var fields = ""
    private val backend = MockHttpEngine()
        .route(HttpMethod.GET, "/vehicles") { ok("""[{"vin":"V","name":"n","model":"m","features":["climate"]}]""") }
        .route(HttpMethod.GET, "/vehicles/V/status") { ok("""{"vin":"V","batteryPercent":60,"rangeKm":300,"odometerKm":100,$fields"reported":{$reported},"updatedAtMillis":${NOW}}""") }
    private val graph = AppGraph(CoreGraph.forTest(httpEngine = backend, clock = FixedClock(DateTimes.fromMillis(NOW))), AppConfig(useMockApi = false)).apply {
        sessionManager.login(Session("t", user = User("u", "n", "13800138000")))
    }

    private fun ok(data: String) = MockHttpEngine.json(200, """{"code":0,"data":$data}""")

    private suspend fun ask(about: String? = null): AssistantReply.Card {
        val call = FunctionCall("vehicle_status", listOfNotNull(about?.let { "about" to it }).toMap())
        return assertIs<AssistantReply.Card>(graph.assistant["vehicle_status"]!!.execute(call))
    }

    @Test
    fun eachPartHasItsOwnAge() = runTest {
        reported = """"energy":$NOW,"doors":${NOW - 5 * hour},"tires":${NOW + 5 * hour}"""
        graph.vehicles.refresh()
        graph.vehicles.refreshStatus()
        val s = graph.vehicles.status.value!!
        assertEquals(
            listOf(Freshness.LIVE, Freshness.STALE, Freshness.UNKNOWN, Freshness.STALE),
            listOf(StatusPart.ENERGY, StatusPart.DOORS, StatusPart.CLIMATE, StatusPart.TIRES).map { s.freshness(it, NOW) },
        )
        // 同一份车况，过了一会就不再是实时的
        assertEquals(Freshness.STALE, s.freshness(StatusPart.ENERGY, NOW + hour))
    }

    /** 接口没给车门字段，默认值是「已上锁」，不能告诉用户锁好了 */
    @Test
    fun assistantNeverClaimsUnreportedState() = runTest {
        reported = """"energy":$NOW"""
        val doors = ask("doors")
        assertFalse("上锁" in doors.text, doors.text)
        assertTrue("没有上报" in doors.text)
        assertEquals("\"未知\"", doors.data["doors"].toString())
        assertFalse("车况正常" in ask().text)

        reported = """"energy":$NOW,"doors":${NOW - 5 * hour}"""
        assertTrue("上报的，现在可能变了" in ask("doors").text)
        // 过期的「没关窗」仍然要提醒，但写明时间
        fields = """"windowsOpen":true,"""
        assertTrue(ask().text.let { "车窗没有关" in it && "上报" in it })

        fields = ""
        reported = """"energy":$NOW,"doors":$NOW,"tires":$NOW"""
        assertTrue("车况正常" in ask().text)
    }

    /** 没有上报过的块里是默认值，不能当成异常 */
    @Test
    fun alertsOnlyComeFromReportedParts() = runTest {
        fields = """"locked":false,"trunkOpen":true,"tires":[{"position":"左前","kpa":180,"normal":false}],"""
        reported = """"energy":$NOW,"doors":${NOW - 5 * hour}"""
        graph.vehicles.refresh()
        graph.vehicles.refreshStatus()
        assertEquals(listOf(StatusAlert.DOORS, StatusAlert.TRUNK), graph.vehicles.status.value!!.alerts())
        reported += ""","tires":$NOW"""
        graph.vehicles.refreshStatus()
        assertEquals(listOf(StatusAlert.TIRES, StatusAlert.DOORS, StatusAlert.TRUNK), graph.vehicles.status.value!!.alerts())
    }

    /** 不知道空调开没开，就不在旧的温度上加减 */
    @Test
    fun oldClimateIsNotAdjusted() = runTest {
        fields = """"acOn":true,"acTargetCelsius":20,"""
        reported = """"climate":${NOW - 5 * hour}"""
        val reply = graph.assistant["ac_adjust"]!!.execute(FunctionCall("ac_adjust", mapOf("up" to "2")))
        assertTrue("不确定" in assertIs<AssistantReply.Text>(reply).text)
    }

    private companion object {
        const val NOW = 1_800_000_000_000
    }
}
