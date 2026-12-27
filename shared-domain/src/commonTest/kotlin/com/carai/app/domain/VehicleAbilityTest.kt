package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.Support
import com.carai.app.domain.vehicle.VehicleAbility
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.support
import com.carai.app.domain.vehicle.supports
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** 两款车、不同配置和系统版本：页面、助手、下发检查都按同一份能力 */
class VehicleAbilityTest {
    private var software = "3.1.0"
    private val sent = mutableListOf<String>()
    private val backend = MockHttpEngine()
        .route(HttpMethod.GET, "/vehicles") {
            ok(
                if (software == "3.1.0") """[$OLD_MODEL,{"vin":"B","name":"b","model":"S1","features":["lock","climate","seat_heat","teleport"],"upgrades":{"camp_mode":"3.2.0"},"softwareVersion":"3.1.0"}]"""
                else """[$OLD_MODEL,{"vin":"B","name":"b","model":"S1","features":["lock","climate","seat_heat","camp_mode"],"softwareVersion":"3.2.0"}]""",
            )
        }
        .route(HttpMethod.GET, "/vehicles/B/software") { ok("""{"version":"$software"}""") }
        .route(HttpMethod.POST, "/vehicles/A/commands") { sent += "A"; ok("""{"id":"c","state":"success"}""") }
        .route(HttpMethod.POST, "/vehicles/B/commands") { sent += "B"; ok("""{"id":"c","state":"success"}""") }
    private val graph = AppGraph(CoreGraph.forTest(httpEngine = backend), AppConfig(useMockApi = false)).apply {
        sessionManager.login(Session("t", user = User("u", "n", "13800138000")))
    }

    private fun ok(data: String) = MockHttpEngine.json(200, """{"code":0,"data":$data}""")
    private fun car() = graph.vehicles.garage.value.current!!

    /** 页面显示什么、下发检查、助手，三处结论必须一样 */
    private suspend fun assertConsistent() = ControlCommand.entries.forEach { command ->
        val supported = car().supports(command)
        assertEquals(supported, graph.vehicles.order(command).errorOrNull() == null, "${car().vin} $command 下发检查")
        val name = VehicleFeature.of(command)?.let { "${it.id}_${if (it.on == command) "on" else "off"}" } ?: return@forEach
        if (!supported) assertIs<AssistantReply.Failed>(graph.assistant[name]!!.execute(FunctionCall(name)), "${car().vin} $name 助手")
    }

    @Test
    fun everyEntryAgrees() = runTest {
        graph.vehicles.refresh()
        graph.vehicles.select("A")
        assertConsistent()
        assertTrue(car().supports(ControlCommand.UNLOCK) && !car().supports(ControlCommand.AC_ON), "没声明的基础功能也算不支持")
        assertTrue(graph.vehicles.chargeSettings().errorOrNull() != null && graph.carApi.destinationTarget() == null)
        graph.vehicles.select("B")
        assertConsistent()
        assertEquals(Support.No, car().support(VehicleAbility.WINDOW))
        assertTrue(sent.isEmpty(), "不支持的都没有发出去")
    }

    @Test
    fun newSoftwareUnlocksFeatures() = runTest {
        graph.vehicles.refresh()
        graph.vehicles.select("B")
        assertEquals(Support.NeedsUpdate("3.2.0"), car().support(VehicleFeature.CAMP_MODE))
        assertTrue("3.2.0" in graph.vehicles.order(ControlCommand.CAMP_MODE_ON).errorOrNull()!!.userMessage)
        software = "3.2.0"
        graph.car.software.current()
        assertTrue(car().supports(VehicleFeature.CAMP_MODE), "装好以后不用重新打开 App")
        assertTrue(graph.vehicles.order(ControlCommand.CAMP_MODE_ON).getOrNull() != null)
    }

    private companion object {
        /** 老服务端没有的字段都不写 */
        const val OLD_MODEL = """{"vin":"A","name":"a","model":"X1","features":["lock"]}"""
    }
}
