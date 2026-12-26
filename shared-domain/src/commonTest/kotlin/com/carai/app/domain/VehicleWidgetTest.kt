package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.widget.FakeHomeWidgetService
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.vehicle.ControlCommand
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VehicleWidgetTest {
    private val widgets = FakeHomeWidgetService()
    private val graph = AppGraph(CoreGraph.forTest(homeWidgetService = widgets), AppConfig())
    private val last get() = widgets.updates.last()

    private fun TestScope.settle() { advanceTimeBy(10_000); runCurrent() }

    @Test
    fun followsTheCarWhileTheAppIsRunning() = runTest {
        graph.core.i18n.select(AppLanguage.ZH_HANS)
        backgroundScope.launch { graph.car.widget.run() }
        settle()
        assertEquals("登录后查看车况", last.hint)

        graph.sessionManager.login(Session("mock-token", user = User("u1", "小李")))
        settle()
        assertEquals(1, widgets.updates.size, "车况没加载出来之前不动")

        graph.vehicles.refresh()
        graph.vehicles.refreshStatus()
        settle()
        val status = graph.vehicles.status.value!!
        assertEquals(status.batteryPercent, last.progress)
        assertEquals("已上锁", last.status)
        assertTrue(last.hint.isEmpty() && last.title.isNotEmpty() && last.link.startsWith("carai://"))

        graph.vehicles.control(ControlCommand.UNLOCK)
        settle()
        assertEquals("未上锁", last.status)
        graph.core.i18n.select(AppLanguage.EN)
        settle()
        assertEquals("Unlocked", last.status, "切换语言后跟着变")

        graph.sessionManager.logout()
        settle()
        assertTrue(last.hint.isNotEmpty() && last.title.isEmpty(), "退出登录后不留车辆信息")
    }
}
