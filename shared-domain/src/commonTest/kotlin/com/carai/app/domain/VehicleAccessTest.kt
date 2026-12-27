package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.DateTimes
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.vehicle.ChargeSettings
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.VehicleRole
import com.carai.app.domain.vehicle.allows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** 车主、家庭成员、授权用户、过期授权：同一条规则，服务端最终决定 */
class VehicleAccessTest {
    private val clock = FixedClock(DateTimes.fromMillis(NOW))
    private var guest = """"permissions":["control"],"accessUntilMillis":${NOW + 1000}"""
    private var revoked = false
    private val sent = mutableListOf<String>()
    private val backend = MockHttpEngine()
        .route(HttpMethod.GET, "/vehicles") { ok("""[${car("owner", "")},${car("family", """"permissions":["control","charge","location","records"],""")},${car("guest", "$guest,")},${car("fleet", """"permissions":[],""")}]""") }
        .route(HttpMethod.GET, "/vehicles/{vin}/status") { ok("""{"vin":"${it.path("vin")}","batteryPercent":60,"rangeKm":1,"odometerKm":1}""") }
        .route(HttpMethod.PUT, "/vehicles/{vin}/charge-settings") { sent += it.path("vin"); ok("{}") }
        .route(HttpMethod.POST, "/vehicles/{vin}/commands") {
            sent += it.path("vin")
            if (revoked) { guest = """"permissions":[]"""; MockHttpEngine.json(200, """{"code":40301,"message":"车主已收回授权"}""") } else ok("""{"id":"c"}""")
        }
        .route(HttpMethod.GET, "/vehicles/{vin}/commands/{id}") { ok("""{"id":"c","state":"success"}""") }
    private val graph = AppGraph(CoreGraph.forTest(httpEngine = backend, clock = clock), AppConfig(useMockApi = false)).apply {
        sessionManager.login(Session("t", user = User("u", "n", "13800138000")))
    }
    private val vehicles = graph.vehicles

    private fun ok(data: String) = MockHttpEngine.json(200, """{"code":0,"data":$data}""")
    private fun car(role: String, extra: String) = """{"vin":"$role","name":"n","model":"m","role":"$role",$extra"features":["lock","find","charge_settings"]}"""

    private suspend fun use(vin: String) {
        vehicles.refresh()
        vehicles.select(vin)
    }

    private fun allowed() = SharePermission.entries.filter { vehicles.garage.value.current!!.allows(it, clock.nowMillis()) }.toSet()

    @Test
    fun oneRuleForEveryRole() = runTest {
        use("owner")
        assertEquals(SharePermission.entries.toSet(), allowed())
        assertTrue(vehicles.currentOwned().getOrNull() != null)
        use("family")
        assertEquals(SharePermission.entries.toSet(), allowed())
        assertTrue(vehicles.currentOwned().errorOrNull() != null, "家庭成员也不能再授权、升级系统")
        use("guest")
        assertEquals(setOf(SharePermission.CONTROL), allowed())
        assertTrue(vehicles.saveChargeSettings("guest", ChargeSettings()).errorOrNull() != null)
        use("fleet")
        assertEquals(VehicleRole.GUEST, vehicles.garage.value.current!!.role, "不认识的关系当作授权用户，不多给权限")
        assertEquals(emptySet(), allowed())
        assertTrue(sent.isEmpty())
    }

    /** 页面开着的时候到期：按钮、车况、助手都要停 */
    @Test
    fun expiredAccessStopsEverywhere() = runTest {
        use("guest")
        assertTrue(vehicles.refreshStatus().getOrNull() != null && vehicles.control(ControlCommand.LOCK).getOrNull() != null)
        clock.advanceMillis(1000)
        sent.clear()
        assertEquals(emptySet(), allowed())
        val reason = vehicles.control(ControlCommand.LOCK).errorOrNull()!!.userMessage
        assertTrue("到期" in reason)
        assertEquals(reason, vehicles.refreshStatus().errorOrNull()!!.userMessage)
        assertTrue(reason in assertIs<AssistantReply.Failed>(graph.assistant["find_car"]!!.execute(FunctionCall("find_car"))).text)
        assertNull(graph.carApi.destinationTarget())
        assertTrue(sent.isEmpty())
        use("guest")
        assertNull(vehicles.status.value, "缓存里的车况也不再显示")
    }

    /** 手机上还显示有权限，服务端已经收回：听服务端的，并更新手机上的 */
    @Test
    fun serverHasTheLastWord() = runTest {
        use("guest")
        revoked = true
        val error = assertIs<AppError.Business>(vehicles.control(ControlCommand.LOCK).errorOrNull())
        assertEquals("车主已收回授权", error.userMessage)
        assertEquals(emptySet(), allowed())
        assertTrue(vehicles.control(ControlCommand.LOCK).errorOrNull() is AppError.Validation)
        assertEquals(1, sent.size, "已经知道没有权限，不再发请求")
    }

    private companion object {
        const val NOW = 1_800_000_000_000
    }
}
