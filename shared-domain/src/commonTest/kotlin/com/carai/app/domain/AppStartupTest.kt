package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.bridge.NativeApi
import com.carai.app.core.config.ConfigKey
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.platform.FakeSystemService
import com.carai.app.core.startup.LaunchGuard
import com.carai.app.core.startup.LaunchMode
import com.carai.app.core.startup.LaunchReason
import com.carai.app.core.storage.InMemoryFileSystem
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.storage.Paths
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
import kotlinx.serialization.builtins.serializer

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

    /** 连续几次打不开后：可选的初始化都不做，用户数据都在，恢复后补上 */
    @Test
    fun safeModeStartsOnlyWhatIsNeededToRecover() = runTest {
        val core = graph.core
        core.launchGuard.begin()
        core.launchGuard.simulate(LaunchGuard.UNSAFE + 1)
        core.launchGuard.begin()
        graph.sessionManager.login(Session("mock-token", user = User("u1", "小李")))
        core.drafts.save("post", "草稿", String.serializer())
        startProcess()
        core.startup.launch(LaunchReason.NORMAL)
        core.startup.onPageShown()
        settle()
        assertEquals(setOf("crash", "system_state", "remote_config"), done)
        assertTrue(system.initializedSdks.isEmpty())
        assertNotNull(graph.sessionManager.token)
        assertEquals("草稿", core.drafts.load("post", String.serializer()))

        core.startup.exitSafeMode()
        settle()
        assertTrue(listOf("push", "realtime", "web_engine").all { it in done }, "$done")
        assertEquals(LaunchMode.NORMAL, core.launchGuard.mode.value)
        core.launchGuard.begin()
        assertEquals(0, core.launchGuard.failures, "恢复后正常运行了一段时间")
    }

    /** 用这份配置启动成功后才算验证过 */
    @Test
    fun healthyLaunchVerifiesTheConfig() = runTest {
        graph.core.launchGuard.begin()
        startProcess()
        graph.core.startup.launch(LaunchReason.NORMAL)
        advanceTimeBy(LaunchGuard.HEALTHY_AFTER_MS + 5_000)
        assertEquals("1", graph.core.files.readText(launchFile), "首页没有显示出来，不算成功")
        graph.core.startup.onPageShown()
        advanceTimeBy(LaunchGuard.HEALTHY_AFTER_MS + 1)
        assertEquals("0", graph.core.files.readText(launchFile))
    }

    /** 一个进程：自己的 AppGraph，和之前的进程共用存储。[config] 是服务端这时给的配置 */
    private inner class Process(var config: String) {
        val graph = AppGraph(
            CoreGraph.forTest(kvFactory = disk, fileSystem = files, httpEngine = object : HttpEngine {
                override suspend fun execute(request: HttpRequest) =
                    if (request.url.endsWith("/config")) MockHttpEngine.json(200, """{"code":0,"data":{"n":"$config"}}""") else backend.execute(request)
            }),
            AppConfig(useMockApi = false),
        )
        val guard get() = graph.core.launchGuard
        val startup get() = graph.core.startup
        val n get() = graph.remoteConfig[ConfigKey.string("n", "内置")]

        /** 走到首页显示出来；宿主在最开始已经记过一笔 */
        fun TestScope.open(shown: Boolean = true) {
            val count = files.readText(Paths.join(files.filesDir, LaunchGuard.FILE))?.toIntOrNull() ?: 0
            files.writeText(Paths.join(files.filesDir, LaunchGuard.FILE), "${count + 1}")
            guard.begin()
            graph.onAppStart(GuardPages("login", "agreement", "bind"))
            graph.agreements.accept(Agreements.PRIVACY)
            graph.registerStartupTasks()
            startup.start(backgroundScope)
            guard.ready()
            startup.launch(LaunchReason.NORMAL)
            if (shown) startup.onPageShown()
            runCurrent()
        }
    }

    private val disk = InMemoryKeyValueStoreFactory()
    private val files = InMemoryFileSystem()
    private fun TestScope.process(config: String, shown: Boolean = true, then: Process.() -> Unit = {}) = Process(config).apply { open(shown); then() }
    private fun TestScope.watched() { advanceTimeBy(LaunchGuard.HEALTHY_AFTER_MS + 1_000); runCurrent() }

    /** 连续失败两次后用的那份：只有真的通过了启动考验的配置才能在这里 */
    private fun TestScope.fallback(): String {
        val core = CoreGraph.forTest(kvFactory = disk, fileSystem = files)
        core.launchGuard.simulate(LaunchGuard.SUSPECT + 1)
        core.launchGuard.begin()
        assertEquals(LaunchMode.VERIFIED_CONFIG, core.launchGuard.mode.value)
        return AppGraph(core, AppConfig(useMockApi = false)).remoteConfig[ConfigKey.string("n", "内置")]
    }

    /** 拿到 [config]，并用它正常启动过一次 */
    private fun TestScope.verified(config: String) {
        process(config) { watched() }
        process(config) { assertEquals(config, n); watched() }
    }

    @Test
    fun leavingBeforeTheEndDoesNotVerifyTheConfig() = runTest {
        verified("好")
        process("新") { watched() }
        process("新") {
            assertEquals("新", n)
            advanceTimeBy(3_000)
            graph.core.lifecycle.update(false)
            advanceTimeBy(1_000)
            graph.core.lifecycle.update(true)
            watched()
        }
        assertEquals("好", fallback(), "首帧后 3 秒就切走了")
    }

    @Test
    fun brokenPageDoesNotVerifyTheConfig() = runTest {
        verified("好")
        process("新") { watched() }
        process("新") { guard.crashed(); watched() }
        assertEquals("好", fallback(), "页面出过异常，进程还活着")
    }

    @Test
    fun onlyTheConfigUsedAtLaunchIsVerified() = runTest {
        verified("一")
        // 启动时用「一」，首页显示后拿到「二」
        process("二", shown = false) { assertEquals("一", n); startup.onPageShown(); watched(); assertEquals("二", n) }
        assertEquals("一", fallback())
    }

    @Test
    fun healthyLaunchReplacesTheVerifiedConfig() = runTest {
        verified("一")
        verified("二")
        assertEquals("二", fallback())
    }

    /** 新配置让首页一打开就崩溃：退回验证过的 → 仍然崩溃进安全模式 → 退出安全模式后正常 → 验证过的那份还在 */
    @Test
    fun fallsBackStepByStepAndKeepsTheVerifiedConfig() = runTest {
        verified("好")
        process("坏", shown = true) { watched() }
        repeat(2) { process("坏", shown = false) { assertEquals("坏", n) } }
        process("坏") { assertEquals("好" to LaunchMode.VERIFIED_CONFIG, n to guard.mode.value) }
        process("坏") {
            assertEquals("内置" to LaunchMode.SAFE, n to guard.mode.value)
            startup.exitSafeMode()
            watched()
        }
        process("坏") { assertEquals(0, guard.failures) }
        assertEquals("好", fallback(), "安全模式用的是内置默认值，不能盖掉验证过的")
    }

    /** 安全模式里恢复完整功能，又马上切走：不算失败；再崩溃才算 */
    @Test
    fun leavingAfterExitingSafeModeIsNotAFailure() = runTest {
        repeat(3) { process("坏", shown = false) }
        process("坏") {
            assertEquals(LaunchMode.SAFE, guard.mode.value)
            graph.core.lifecycle.update(false); runCurrent()
            graph.core.lifecycle.update(true); runCurrent()
            startup.exitSafeMode()
            graph.core.lifecycle.update(false); runCurrent()
        }
        process("坏") {
            assertEquals(LaunchMode.VERIFIED_CONFIG, guard.mode.value, "用户自己离开的，不再加一次失败")
        }
        process("坏") {
            assertEquals(LaunchMode.SAFE, guard.mode.value, "又失败一次")
        }
    }

    private val launchFile get() = Paths.join(graph.core.files.filesDir, LaunchGuard.FILE)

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
