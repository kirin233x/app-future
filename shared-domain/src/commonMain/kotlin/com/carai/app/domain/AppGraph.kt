package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.env.EnvIds
import com.carai.app.core.env.EnvironmentManager
import com.carai.app.core.storage.KvIds
import com.carai.app.core.log.LogLevel
import com.carai.app.core.net.HeadersInterceptor
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.LoggingInterceptor
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.RetryInterceptor
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.auth.AuthInterceptor
import com.carai.app.domain.auth.AuthRepository
import com.carai.app.domain.auth.LoginRequiredInterceptor
import com.carai.app.domain.auth.LoginUseCase
import com.carai.app.domain.auth.LogoutUseCase
import com.carai.app.domain.auth.RemoteAuthRepository
import com.carai.app.domain.auth.SendSmsCodeUseCase
import com.carai.app.domain.env.AppEnvironments
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.domain.session.LogoutReason
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.SessionStore
import com.carai.app.domain.settings.SettingsRepository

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

    // ---- 全局状态 ----
    val sessionManager by lazy { SessionManager(SessionStore(core.kv(KvIds.SESSION)), core.clock) }
    val settings by lazy { SettingsRepository(core.kv(KvIds.SETTINGS)) }

    /** 环境管理（现网 / 镜像 / 预发布）；切换后接口地址立即生效，并清理登录态 */
    val env: EnvironmentManager by lazy {
        EnvironmentManager(core.kv(KvIds.SETTINGS), AppEnvironments.all(config.apiBaseUrl), EnvIds.PROD, switchable = config.debug).also {
            it.addListener { _, new ->
                sessionManager.logout(LogoutReason.ENV_CHANGED)
                core.tracker.putCommonParams(mapOf("env" to new.id))
            }
        }
    }

    // ---- 网络 ----
    /** 业务接口客户端：公共头 → 登录态 → 日志 → 重试 */
    val apiClient: HttpClient by lazy {
        val engine = if (config.useMockApi) MockApi.install(MockHttpEngine(latencyMs = 300)) else core.httpEngine
        HttpClient(
            engine = engine,
            config = HttpConfig(baseUrlProvider = { env.current.value.apiBaseUrl }),
            interceptors = listOf(
                HeadersInterceptor { commonHeaders() },
                AuthInterceptor(sessionManager),
                LoggingInterceptor(if (config.debug) LogLevel.DEBUG else LogLevel.INFO, logBody = config.debug),
                RetryInterceptor(),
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

    // ---- UseCase ----
    val sendSmsCode get() = SendSmsCodeUseCase(authRepository)
    val login get() = LoginUseCase(authRepository, sessionManager)
    val logout get() = LogoutUseCase(sessionManager)

    private var started = false

    /**
     * App 启动后（首个页面渲染完成、原生 Module 可用时）调用一次：
     * 埋点公共参数、用户 ID 同步、路由登录拦截。由 shared-ui-kuikly 的 AppPage 自动调用。
     */
    fun onAppStart(loginPage: String) {
        if (started) return
        started = true
        core.router.addInterceptor(LoginRequiredInterceptor(sessionManager, loginPage))
        val d = core.device
        core.tracker.putCommonParams(
            mapOf("platform" to d.platformName, "os" to d.osVersion, "app_version" to d.appVersion, "env" to env.current.value.id),
        )
        core.tracker.setUserId(sessionManager.current?.user?.id)
        sessionManager.addListener { core.tracker.setUserId(it?.user?.id) }
        settings.recordLaunch()
    }

    private fun commonHeaders(): Map<String, String> {
        val d = core.device
        return mapOf(
            "X-Platform" to d.platformName,
            "X-OS-Version" to d.osVersion,
            "X-App-Version" to d.appVersion,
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
