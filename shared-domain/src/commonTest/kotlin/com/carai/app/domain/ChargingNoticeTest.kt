package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.notify.FakeNotificationService
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.charging.ChargingNotice
import com.carai.app.domain.message.MessageType
import com.carai.app.domain.message.ReceiveMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChargingNoticeTest {
    @Test
    fun followsChargingAndSettings() = runTest {
        val service = FakeNotificationService()
        val g = AppGraph(CoreGraph.forTest(notificationService = service), AppConfig(useMockApi = true))
        g.login("13800138000", "123456")
        g.vehicles.refresh()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { ChargingNotice(g.vehicles, g.messageApi, g.core.notifications, g.clock).run() }
        fun shown() = service.shown[ChargingNotice.ID]
        assertNull(shown(), "没充电时不显示")

        val charging = g.vehicles.bind("LCARA100000000002").getOrNull()!!
        g.vehicles.select(charging.vin)
        assertTrue(g.vehicles.refreshStatus().getOrNull()!!.charging)
        val status = g.vehicles.status.value!!
        assertEquals(charging.vin to status.batteryPercent, status.vin to shown()?.progress)
        assertTrue("${status.batteryPercent}%" in shown()!!.title)

        g.message.notificationSettings.setMode(listOf(MessageType.VEHICLE_REMINDER), ReceiveMode.BLOCK)
        assertNull(shown(), "关闭用车提醒后收起")
        g.message.notificationSettings.setMode(listOf(MessageType.VEHICLE_REMINDER), ReceiveMode.NOTIFY)
        assertTrue(shown() != null)
        g.sessionManager.logout()
        assertNull(shown(), "登出后收起")
    }
}
