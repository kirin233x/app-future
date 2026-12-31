package com.carai.app.ui.runtime

import com.carai.app.core.CoreGraph
import com.carai.app.core.bridge.NativeApi
import com.carai.app.core.log.Logger
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformType
import com.carai.app.core.startup.LaunchReason
import com.carai.app.core.startup.StartupStage
import com.carai.app.core.startup.StartupTask
import com.carai.app.domain.App
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.domain.host.NativeEndpoints
import com.carai.app.ui.assistant.AssistantSkills
import com.carai.app.ui.router.AppRoutes
import com.carai.app.ui.router.DesktopShortcuts
import com.carai.app.uikit.bridge.RoutingChannel
import com.carai.app.uikit.bridge.kuiklyPlatformServices
import com.carai.app.uikit.page.Kit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * App 运行时：在宿主启动时（Application / AppDelegate / EntryAbility）初始化一次，
 * 之后 **Kuikly 页面与原生页面共用同一份** CoreGraph（[Kit.core]）与 AppGraph（[App.graph]）——
 * 登录态、环境、主题、埋点公共参数只有一个数据源。
 *
 * ```
 * // 宿主（经 shared-umbrella 的 AppHost）
 * AppHost.start(hostBridge, configJson)
 * // Android 原生页面也可以直接用 Kotlin API（主线程）
 * AppRuntime.scope.launch { AppRuntime.graph.login(phone, code) }
 * ```
 * 宿主没有调用 [start] 时，第一个 Kuikly 页面会用 pageData 初始化（[ensureForKuikly]），此时只支持 Kuikly 页面。
 */
object AppRuntime {
    private val log = Logger("AppRuntime")
    private var _scope: CoroutineScope? = null
    private var dispatcher: HostDispatcher? = null

    val isStarted: Boolean get() = App.isInstalled
    val graph: AppGraph get() = App.graph

    /** 原生页面的 JSON 接口（接口清单在 domain 的 NativeEndpoints；文档 docs/modules/native-api.md） */
    val api = NativeApi()

    /** 运行在宿主主线程的协程作用域（NativeApi、原生页面用）；进程级，不随页面取消 */
    val scope: CoroutineScope get() = _scope ?: error(NOT_STARTED)

    /** 新建一个跑在宿主主线程的作用域：原生页面持有，页面销毁时 cancel（Android 原生页面直接用 Kotlin API 时） */
    fun newScope(): CoroutineScope = CoroutineScope(SupervisorJob() + (dispatcher ?: error(NOT_STARTED)) + Kit.core.crash.handler("native"))

    private const val NOT_STARTED = "AppRuntime 未通过宿主启动：请在 Application / AppDelegate / EntryAbility 里调用 AppHost.start"

    /**
     * 宿主启动入口（主线程调用）。只做所有场景都要的初始化，之后由拉起进程的入口调 [launch]。
     * [config] 是 JSON 字符串，键与 Kuikly pageData 一致：
     * `platform`(android|ios|ohos)、`osVersion`、`appVersion`、`deviceModel`、`versionCode`、`brand`、`channel`、`screenWidth`、`screenHeight`、`isDarkMode`、
     * `language`（BCP-47）、`fontScale`（系统字号倍率）、
     * `processStartMs`（进程启动时刻，毫秒；统计冷启动耗时，可不传）、
     * `apiBaseUrl`、`apiAccessKey`、`apiSecretKey`、`useMockApi`、`realApis`（逗号分隔）、`debug`、`llmBaseUrl`、`llmApiKey`、`llmModel`
     */
    fun start(host: HostBridge, config: String) {
        if (isStarted) return
        val conf = parseConfig(config)
        RoutingChannel.hostChannel = HostChannel(host)
        dispatcher = HostDispatcher(host)
        install(deviceInfoFrom(conf), appConfigFrom { conf[it] })
        Kit.core.launchGuard.begin()
        conf["processStartMs"]?.toDoubleOrNull()?.let { Kit.core.perf.onLaunch(it.toLong()) }
        _scope = CoroutineScope(SupervisorJob() + dispatcher!! + Kit.core.crash.handler("runtime"))
        api.scope = _scope
        NativeEndpoints.register(api, graph)
        graph.onAppStart(AppRoutes.guardPages)
        graph.registerStartupTasks()
        graph.core.startup.register(
            listOf(StartupTask("shortcuts", StartupStage.IDLE) { s -> s.launch { graph.core.i18n.language.collect { graph.core.system.setShortcuts(DesktopShortcuts.menu) } } }),
        )
        graph.core.startup.start(scope)
        graph.core.launchGuard.ready()
        log.i("started by host: ${graph.core.device.platformName} env=${graph.env.current.value.id}")
    }

    /** 告诉共享层进程为什么被拉起，只执行这个原因需要的启动任务。[reason] 见 [LaunchReason] */
    fun launch(reason: String) {
        val known = LaunchReason.of(reason) ?: return log.w("unknown launch reason: $reason")
        graph.core.startup.launch(known)
    }

    /** 宿主未接入时由 Kuikly 页面兜底初始化（AppPage.onSetup） */
    internal fun ensureForKuikly(device: () -> DeviceInfo, param: (String) -> String?) {
        if (isStarted) return
        install(device(), appConfigFrom(param))
    }

    private fun install(device: DeviceInfo, config: AppConfig) {
        if (!Kit.isInstalled) Kit.install(CoreGraph(kuiklyPlatformServices(device)))
        App.install(AppGraph(Kit.core, config) { AssistantSkills.all(Kit.core) })
        AppRoutes.register(Kit.core.router)
        installModuleViews()
    }

    private fun parseConfig(raw: String): Map<String, String> {
        val obj = runCatching { com.carai.app.core.json.AppJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return emptyMap()
        return obj.mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull ?: v.toString() }
    }

    private fun deviceInfoFrom(c: Map<String, String>) = DeviceInfo(
        platform = when (c["platform"]?.lowercase()) {
            "android" -> PlatformType.ANDROID
            "ios" -> PlatformType.IOS
            "ohos", "harmonyos" -> PlatformType.OHOS
            else -> PlatformType.UNKNOWN
        },
        osVersion = c["osVersion"].orEmpty(),
        appVersion = c["appVersion"].orEmpty(),
        deviceModel = c["deviceModel"].orEmpty(),
        screenWidth = c["screenWidth"]?.toFloatOrNull() ?: 0f,
        screenHeight = c["screenHeight"]?.toFloatOrNull() ?: 0f,
        systemDarkMode = c["isDarkMode"].isTrue(),
        systemLanguage = c["language"].orEmpty(),
        systemFontScale = c["fontScale"]?.toFloatOrNull() ?: 1f,
        versionCode = c["versionCode"]?.toLongOrNull() ?: 0,
        brand = c["brand"].orEmpty(),
        channel = c["channel"].orEmpty(),
    )

    /** 宿主配置 → AppConfig（Kuikly pageData 与宿主启动配置共用同一套键） */
    fun appConfigFrom(param: (String) -> String?): AppConfig {
        val default = AppConfig()
        return AppConfig(
            apiBaseUrl = param("apiBaseUrl").orEmpty(),
            useMockApi = param("useMockApi").let { if (it.isNullOrBlank()) default.useMockApi else it.isTrue() },
            realApis = param("realApis").orEmpty().split(',').map { it.trim() }.filterTo(linkedSetOf()) { it.isNotEmpty() },
            llm = LlmConfig(param("llmBaseUrl").orEmpty(), param("llmApiKey").orEmpty(), param("llmModel").orEmpty()),
            apiAccessKey = param("apiAccessKey").orEmpty(),
            apiSecretKey = param("apiSecretKey").orEmpty(),
            // 宿主漏传时按正式包处理：调试包能跳过证书校验、切换环境，不能是默认值
            debug = param("debug").isTrue(),
        )
    }

    private fun String?.isTrue() = this == "1" || this.equals("true", ignoreCase = true)
}
