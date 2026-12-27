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
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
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
    ) { assistantBuilt++; listOf(PageSkill) }

    private var assistantBuilt = 0

    /** 和业务模块的「锁车」说法重复 */
    private object PageSkill : AssistantSkill {
        override val id = "page"
        override val group = SkillGroup.APP
        override val functions = listOf(AssistantFunction("page_open", "打开页面", "", FunctionRisk.LOW, listOf("锁车", "打开测试页")) { AssistantReply.Text("") })
    }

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
        assertEquals(0, assistantBuilt, "用到之前不创建")
    }

    /** 登记助手技能会创建所有业务模块，只有真的用到助手才做，而且只做一次 */
    @Test
    fun assistantIsBuiltOnFirstUse() = runTest {
        startProcess()
        LaunchReason.entries.forEach { graph.core.startup.launch(it) }
        graph.core.startup.onPageShown()
        settle()
        assertEquals(0, assistantBuilt)
        repeat(3) { graph.assistantSession() }
        assertEquals(1, assistantBuilt)
        val names = graph.assistant.functions.map { it.name }
        assertEquals("page_open", names.last())
        assertTrue(listOf("vehicle_lock", "scene_run", "message_unread", "order_latest").all { it in names }, "$names")
        assertEquals("vehicle_lock", graph.assistant.matchExample("锁车")?.name, "说法重复时业务模块优先")
        assertEquals("page_open", graph.assistant.matchExample("打开测试页")?.name)
    }
}
