package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.bridge.NativeApi
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.platform.FakeSystemService
import com.carai.app.core.startup.LaunchReason
import com.carai.app.core.time.SystemClock
import com.carai.app.core.widget.FakeHomeWidgetService
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.host.NativeEndpoints
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 后台拉起时只初始化用得到的部分 */
class AppStartupTest {
    private val requests = mutableListOf<String>()
    private val system = FakeSystemService()
    private val widgets = FakeHomeWidgetService()
    private val backend = MockApi.install(MockHttpEngine(), SystemClock)
    private val graph = AppGraph(
        CoreGraph.forTest(systemService = system, homeWidgetService = widgets, httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest) = backend.execute(request).also { requests += request.url }
        }),
        AppConfig(useMockApi = false),
    )

    private fun TestScope.startProcess() {
        graph.onAppStart(GuardPages("login", "agreement", "bind"))
        graph.agreements.accept(Agreements.PRIVACY)
        graph.registerStartupTasks()
        graph.core.startup.start(backgroundScope)
        runCurrent()
    }

    private fun TestScope.settle() {
        advanceTimeBy(20_000)
        runCurrent()
    }

    private val done get() = graph.core.startup.records.value.map { it.name }.toSet()

    @Test
    fun bluetoothStartsNothingElse() = runTest {
        startProcess()
        graph.core.startup.launch(LaunchReason.BLUETOOTH)
        settle()
        assertEquals(setOf("crash", "system_state"), done)
        assertTrue(requests.isEmpty(), "不联网：$requests")
        assertTrue(system.initializedSdks.isEmpty())
        assertNull(graph.core.notifications.token.value, "不注册推送")
        assertEquals(0, graph.settings.launchCount)
    }

    @Test
    fun pushStartsOnlyPush() = runTest {
        startProcess()
        graph.core.startup.launch(LaunchReason.PUSH)
        settle()
        assertEquals(setOf("crash", "system_state", "push"), done)
        assertNotNull(graph.core.notifications.token.value)
        assertTrue(requests.all { it.endsWith("/push/bind") }, "$requests")
        assertTrue(system.initializedSdks.isEmpty())
    }

    @Test
    fun refreshingTheWidgetOnlyAsksForTheCar() = runTest {
        startProcess()
        graph.sessionManager.login(Session("mock-token", user = User("u1", "小李")))
        val api = NativeApi().also { it.scope = backgroundScope; NativeEndpoints.register(it, graph) }
        graph.core.startup.launch(LaunchReason.WIDGET)
        var reply = ""
        api.call("widget.refresh", "{}") { reply = it }
        settle()
        assertTrue("true" in reply, reply)
        assertEquals(setOf("crash", "system_state"), done)
        assertEquals(1, widgets.updates.size)
        assertTrue(requests.size == 2 && requests.all { "/vehicles" in it }, "$requests")
        assertTrue(system.initializedSdks.isEmpty())
        assertNull(graph.core.notifications.token.value)
    }

    @Test
    fun widgetRefreshDoesNothingBeforeThePrivacyConsent() = runTest {
        val api = NativeApi().also { it.scope = backgroundScope; NativeEndpoints.register(it, graph) }
        graph.sessionManager.login(Session("mock-token", user = User("u1", "小李")))
        api.call("widget.refresh", "{}") { }
        settle()
        assertTrue(requests.isEmpty() && widgets.updates.isEmpty())
    }

    @Test
    fun openingTheAppStartsEverything() = runTest {
        startProcess()
        graph.core.startup.launch(LaunchReason.NORMAL)
        runCurrent()
        assertTrue(requests.isEmpty(), "首页画出来之前不联网")
        graph.core.startup.onPageShown()
        settle()
        assertTrue(listOf("remote_config", "push", "realtime", "message_unread", "car_charging_notice", "car_widget", "web_engine", "promotions", "splash_images", "clean_temp_files").all { it in done }, "$done")
        assertEquals(1, graph.settings.launchCount)
        assertEquals(listOf("web_engine"), system.initializedSdks)
    }
}
