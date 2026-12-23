package com.carai.app.domain

import com.carai.app.domain.community.Post
import com.carai.app.core.CoreGraph
import com.carai.app.core.env.EnvIds
import com.carai.app.core.env.EnvironmentManager
import com.carai.app.core.storage.KvIds
import com.carai.app.core.log.LogLevel
import com.carai.app.core.crash.CrashHttpInterceptor
import com.carai.app.core.crash.HttpCrashUploader
import com.carai.app.core.net.DedupeInterceptor
import com.carai.app.core.net.HeadersInterceptor
import com.carai.app.core.net.OfflineSimulator
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.LoggingInterceptor
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.RetryInterceptor
import com.carai.app.domain.agreement.AgreementManager
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.auth.AuthInterceptor
import com.carai.app.domain.auth.AuthRepository
import com.carai.app.domain.auth.LoginUseCase
import com.carai.app.domain.auth.LogoutUseCase
import com.carai.app.domain.auth.RemoteAuthRepository
import com.carai.app.domain.auth.SendSmsCodeUseCase
import com.carai.app.domain.community.CommunityRepository
import com.carai.app.domain.community.LikeHandler
import com.carai.app.domain.community.RemoteCommunityRepository
import com.carai.app.domain.community.ToggleLikeUseCase
import com.carai.app.domain.env.AppEnvironments
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.domain.mall.MallRepository
import com.carai.app.domain.mall.RemoteMallRepository
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.router.installAppRules
import com.carai.app.domain.service.CreateBookingUseCase
import com.carai.app.domain.service.RemoteServiceRepository
import com.carai.app.domain.service.ServiceRepository
import com.carai.app.domain.session.LogoutReason
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.SessionStore
import com.carai.app.domain.settings.SettingsRepository
import com.carai.app.domain.user.RemoteUserRepository
import com.carai.app.domain.user.UserRepository
import com.carai.app.domain.vehicle.RemoteVehicleRepository
import com.carai.app.domain.vehicle.VehicleManager

/** App 级配置：由宿主（pageData / BuildConfig / plist / rawfile）传入 */
data class AppConfig(
    /** 覆盖「现网」环境的接口地址；空 = 用 [AppEnvironments] 里的默认值 */
    val apiBaseUrl: String = "",
    /** 后端未就绪时用 [MockApi] 本地模拟接口 */
    val useMockApi: Boolean = true,
    val llm: LlmConfig = LlmConfig("", "", ""),
    /** 调试包：可切环境、打 body 日志、显示调试面板 */
    val debug: Boolean = true,
)

/**
 * 业务域的依赖容器（手写 DI）。所有 Repository / UseCase / 全局状态都从这里取，保证单例、便于替换和单测。
 *
 * 新增一个业务：
 * 1. 在 domain 下建包（如 `vehicle/`），写 Model + Repository 接口 + 实现 + UseCase
 * 2. 在这里加 `val vehicleRepository by lazy { ... }`
 * 3. 页面里 `App.graph.vehicleRepository` 使用
 */
class AppGraph(val core: CoreGraph, val config: AppConfig) {
    val clock get() = core.clock

    init {
        // 合规：确认用户已同意隐私协议之前不采集埋点，见 onAppStart
        core.tracker.enabled = false
        core.currentUserId = { sessionManager.current?.user?.id }
    }

    // ---- 全局状态 ----
    val sessionManager by lazy { SessionManager(SessionStore(core.kv(KvIds.SESSION)), core.clock) }
    val settings by lazy { SettingsRepository(core.kv(KvIds.SETTINGS)) }

    /** 协议同意状态（隐私、控车、社区） */
    val agreements by lazy { AgreementManager(core.kv(KvIds.SETTINGS)) { sessionManager.current?.user?.id } }

    /** 车库 / 车况 / 控车指令 */
    val vehicles by lazy { VehicleManager(RemoteVehicleRepository(apiClient), sessionManager, core.cache, core.kv(KvIds.SETTINGS)) }

    /** 环境管理（现网 / 镜像 / 预发布）；切换后接口地址立即生效，并清理登录态和业务缓存 */
    val env: EnvironmentManager by lazy {
        EnvironmentManager(core.kv(KvIds.SETTINGS), AppEnvironments.all(config.apiBaseUrl), EnvIds.PROD, switchable = config.debug).also {
            it.addListener { _, new ->
                sessionManager.logout(LogoutReason.ENV_CHANGED)
                core.cache.clear()
                core.offline.clear()
                core.crash.setContext("env", new.id)
                core.tracker.putCommonParams(mapOf("env" to new.id))
            }
        }
    }

    // ---- 网络 ----
    /** 业务接口客户端：公共头 → 登录态 → 并发去重 → 崩溃轨迹 → 日志 → 重试 */
    val apiClient: HttpClient by lazy {
        val engine = if (config.useMockApi) MockApi.install(MockHttpEngine(latencyMs = 300), core.clock) else core.httpEngine
        HttpClient(
            engine = engine,
            config = HttpConfig(baseUrlProvider = { env.current.value.apiBaseUrl }),
            interceptors = listOfNotNull(
                HeadersInterceptor { commonHeaders() },
                AuthInterceptor(sessionManager),
                DedupeInterceptor(),
                CrashHttpInterceptor(core.crash),
                LoggingInterceptor(if (config.debug) LogLevel.DEBUG else LogLevel.INFO, logBody = config.debug),
                RetryInterceptor(),
                if (config.debug) OfflineSimulator(core.network) else null,
            ),
            json = core.json,
        )
    }

    /** 大模型客户端：绝对 URL、长超时、不打 body（含 API Key 的请求不记录完整内容） */
    val llmClient: HttpClient by lazy {
        core.httpClient(HttpConfig(timeoutSeconds = 90), listOf(LoggingInterceptor(LogLevel.INFO, logBody = false)))
    }

    // ---- Repository ----
    val authRepository: AuthRepository by lazy { RemoteAuthRepository(apiClient, core.clock) }
    val userRepository: UserRepository by lazy { RemoteUserRepository(apiClient) }
    val communityRepository: CommunityRepository by lazy { RemoteCommunityRepository(apiClient, core.cache) { id -> core.offline.pending(LikeHandler.mergeKey(id), Post.serializer()) } }
    val mallRepository: MallRepository by lazy { RemoteMallRepository(apiClient, core.cache) }
    val serviceRepository: ServiceRepository by lazy { RemoteServiceRepository(apiClient) }

    // ---- UseCase ----
    val sendSmsCode get() = SendSmsCodeUseCase(authRepository)
    val login get() = LoginUseCase(authRepository, sessionManager)
    val logout get() = LogoutUseCase(sessionManager)
    val toggleLike get() = ToggleLikeUseCase(communityRepository, core.events, core.offline)
    val createBooking get() = CreateBookingUseCase(serviceRepository, core.clock)

    private var started = false
    private var trackingReady = false

    /**
     * App 启动后（首个页面渲染完成、原生 Module 可用时）调用一次：
     * 路由前置条件（登录 / 协议 / 绑车）、埋点。由 shared-ui-kuikly 的 AppRuntime / AppPage 自动调用。
     */
    fun onAppStart(pages: GuardPages) {
        if (started) return
        started = true
        core.router.installAppRules(pages, sessionManager, agreements, vehicles)
        settings.recordLaunch()
        core.offline.register(LikeHandler(communityRepository, core.events))
        core.crash.setContext("env", env.current.value.id)
        core.crash.setUser(core.currentUserId())
        var uid = core.currentUserId()
        sessionManager.addListener { s ->
            val next = s?.user?.id
            if (next == uid) return@addListener
            uid = next
            core.crash.setUser(next)
            core.cache.clearUserData()
            // 重新登录后继续提交该用户离线时留下的操作
            core.offline.wake()
        }
        if (agreements.isAccepted(Agreements.PRIVACY)) startTracking()
        agreements.addListener { a, ok -> if (a == Agreements.PRIVACY) { if (ok) startTracking() else stopTracking() } }
    }

    /** 隐私协议同意后才执行；依赖用户授权的 SDK 初始化也放这里 */
    private fun startTracking() {
        core.tracker.enabled = true
        if (core.crash.uploader == null) core.crash.uploader = HttpCrashUploader(apiClient)
        core.crash.uploadEnabled = true
        // 授权前登录的用户 id 没有传给崩溃 SDK，这里补上
        core.crash.setUser(core.currentUserId())
        if (trackingReady) return
        trackingReady = true
        val d = core.device
        core.tracker.putCommonParams(
            mapOf("platform" to d.platformName, "os" to d.osVersion, "app_version" to d.appVersion, "env" to env.current.value.id),
        )
        core.tracker.setUserId(sessionManager.current?.user?.id)
        sessionManager.addListener { core.tracker.setUserId(it?.user?.id) }
    }

    /** 撤回隐私授权：停止采集与上报，崩溃只留在本地 */
    private fun stopTracking() {
        core.tracker.enabled = false
        core.crash.uploadEnabled = false
    }

    private fun commonHeaders(): Map<String, String> {
        val d = core.device
        return mapOf(
            "X-Platform" to d.platformName,
            "X-OS-Version" to d.osVersion,
            "X-App-Version" to d.appVersion,
            "Accept-Language" to core.i18n.acceptLanguage,
        )
    }
}

/**
 * 进程级入口。Kuikly 页面由框架创建、无法构造注入，所以在 BasePage 里 [install] 一次，
 * 之后通过 [App.graph] 取依赖。单测里直接 new AppGraph，不要用这个全局对象。
 */
object App {
    private var instance: AppGraph? = null

    val isInstalled: Boolean get() = instance != null
    val graph: AppGraph get() = instance ?: error("AppGraph 未初始化：页面需继承 BasePage，或先调用 App.install()")

    fun install(graph: AppGraph) {
        instance = graph
    }
}
