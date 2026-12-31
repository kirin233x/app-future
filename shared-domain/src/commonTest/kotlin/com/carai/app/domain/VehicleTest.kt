package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.support.FaultyBackend
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.Destination
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.isOn
import com.carai.app.domain.vehicle.supports
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 登录好、车库已加载的业务容器 */
internal suspend fun ownerGraph(backend: FaultyBackend? = null): AppGraph = (if (backend == null) AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true)) else AppGraph(CoreGraph.forTest(httpEngine = backend), AppConfig(useMockApi = false))).apply {
    login("13812345678", MockApi.MOCK_SMS_CODE)
    vehicles.refresh()
}

/** 按真实步骤下发：准备 → 需要确认的先验证身份 → 执行 */
internal suspend fun AppGraph.control(command: ControlCommand): AppResult<VehicleStatus> = vehicles.order(command).flatMap { order ->
    if (command.warning == null) vehicles.control(order) else approver.approve(order, "").flatMap { vehicles.control(order, it) }
}

/** 车型能力 */
class VehicleTest {
    @Test
    fun featureTurnsOnAndOff() = runTest {
        val g = ownerGraph()
        VehicleFeature.entries.forEach { f ->
            assertTrue(g.control(f.on).getOrNull()!!.isOn(f), f.id)
            assertFalse(g.control(f.off).getOrNull()!!.isOn(f), f.id)
        }
        // 宠物和露营模式只能开一个，关掉空调就一起退出
        g.control(ControlCommand.PET_MODE_ON)
        val camp = g.control(ControlCommand.CAMP_MODE_ON).getOrNull()!!
        assertEquals(listOf(VehicleFeature.CAMP_MODE.id), camp.active)
        assertTrue(camp.acOn)
        assertFalse(g.control(ControlCommand.AC_OFF).getOrNull()!!.isOn(VehicleFeature.CAMP_MODE))
    }

    /** 排好的顺序刷新后还在；不会顺便把当前车换掉；新绑的在最后；换账号不受影响 */
    @Test
    fun myOrderIsKeptAndDoesNotChangeTheCurrentCar() = runTest {
        val g = ownerGraph()
        val first = g.vehicles.garage.value.current!!.vin
        fun order() = g.vehicles.garage.value.vehicles.map { it.vin }
        g.vehicles.bind("LTESTCAR000000001"); g.vehicles.bind("LTESTCAR000000002")
        g.vehicles.select(first)
        g.vehicles.reorder(listOf("LTESTCAR000000002", first, "LTESTCAR000000001"))
        assertEquals(listOf("LTESTCAR000000002", first, "LTESTCAR000000001"), order())
        assertEquals(first, g.vehicles.garage.value.current?.vin)
        g.vehicles.refresh()
        assertEquals(listOf("LTESTCAR000000002", first, "LTESTCAR000000001"), order(), "刷新后顺序丢了")
        g.vehicles.bind("LTESTCAR000000003")
        assertEquals("LTESTCAR000000003", order().last())
    }

    @Test
    fun unsupportedFeatureIsNeverSent() = runTest {
        val g = ownerGraph()
        g.vehicles.bind("LCARA100000000009")
        val car = g.vehicles.garage.value.current!!
        assertFalse(car.supports(VehicleFeature.SEAT_HEAT))
        assertTrue(car.supports(ControlCommand.UNLOCK))
        val error = assertIs<AppError.Validation>(g.control(ControlCommand.SEAT_HEAT_ON).errorOrNull())
        assertTrue("座椅加热" in error.userMessage)
        assertTrue(g.vehicles.commandRecords(null, 20).getOrNull()!!.items.isEmpty(), "不支持的指令不能发出去")
    }

    @Test
    fun destinationGoesToCurrentVehicle() = runTest {
        val g = ownerGraph()
        assertTrue(g.vehicles.sendDestination(Destination("科技园超充站", 22.54, 113.93)).getOrNull() != null)
        val guest = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))
        assertTrue(guest.vehicles.sendDestination(Destination("x", 0.0, 0.0)).errorOrNull() != null)
    }

    /** 按钮、助手、场景的确认都看这一处；助手里不能漏 */
    @Test
    fun riskyCommandsNeedConfirmationInAssistant() = runTest {
        val g = ownerGraph()
        val risky = ControlCommand.entries.filter { it.warning != null }
        assertEquals(
            setOf(ControlCommand.UNLOCK, ControlCommand.WINDOW_OPEN, ControlCommand.TRUNK_OPEN, ControlCommand.SENTRY_OFF, ControlCommand.PET_MODE_OFF, ControlCommand.CAMP_MODE_OFF), risky.toSet(),
        )
        risky.forEach { c ->
            val f = assertNotNull(g.assistant.functions.firstOrNull { it.warning == c.warning && it.title.contains(c.label.takeLast(2)) }, c.name)
            assertEquals(FunctionRisk.HIGH, f.risk, c.name)
        }
        assertEquals("seat_heat_on", g.assistant.matchExample("打开座椅加热")?.name)
        assertEquals("pet_mode_off", g.assistant.matchExample("把宠物模式关了")?.name)
    }
}
