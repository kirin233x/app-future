package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.kv.KvIds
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
import com.carai.app.domain.auth.LoginUseCase
import com.carai.app.domain.auth.LogoutUseCase
import com.carai.app.domain.auth.RemoteAuthRepository
import com.carai.app.domain.auth.SendSmsCodeUseCase
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.SessionStore
import com.carai.app.domain.settings.SettingsRepository

/** App 级配置：由宿主（pageData / BuildConfig / plist / rawfile）传入 */
data class AppConfig(
    val apiBaseUrl: String = "https://api.example.com/v1",
    /** 后端未就绪时用 [MockApi] 本地模拟接口 */
    val useMockApi: Boolean = true,
    val llm: LlmConfig = LlmConfig("", "", ""),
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

    // ---- 网络 ----
    /** 业务接口客户端：公共头 → 登录态 → 日志 → 重试 */
    val apiClient: HttpClient by lazy {
        val engine = if (config.useMockApi) MockApi.install(MockHttpEngine(latencyMs = 300)) else core.httpEngine
        HttpClient(
            engine = engine,
            config = HttpConfig(baseUrl = config.apiBaseUrl),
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
