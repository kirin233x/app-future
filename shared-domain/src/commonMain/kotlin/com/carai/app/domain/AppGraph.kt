package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.badge.BadgeTree
import com.carai.app.core.config.ConfigBase
import com.carai.app.core.config.Experiments
import com.carai.app.core.config.RemoteConfig
import com.carai.app.core.crash.CrashHttpInterceptor
import com.carai.app.core.crash.HttpCrashUploader
import com.carai.app.core.env.EnvIds
import com.carai.app.core.env.EnvironmentManager
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.DedupeInterceptor
import com.carai.app.core.net.HeadersInterceptor
import com.carai.app.core.net.HttpCacheInterceptor
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpDebugSettings
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.OfflineSimulator
import com.carai.app.core.net.RetryInterceptor
import com.carai.app.core.net.ServerTimeInterceptor
import com.carai.app.core.net.Url
import com.carai.app.core.net.socket.SocketClient
import com.carai.app.core.net.socket.SocketRequest
import com.carai.app.core.net.unwrap
import com.carai.app.core.perf.PerfHttpInterceptor
import com.carai.app.core.recent.RecentList
import com.carai.app.core.startup.LaunchMode
import com.carai.app.core.storage.KvIds
import com.carai.app.core.trace.TraceInterceptor
import com.carai.app.core.update.UpdateChecker
import com.carai.app.core.web.WebApi
import com.carai.app.domain.agreement.AgreementManager
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.ApiSources
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.assistant.AppSkill
import com.carai.app.domain.assistant.AssistantHabits
import com.carai.app.domain.assistant.AssistantHistory
import com.carai.app.domain.assistant.AssistantOwner
import com.carai.app.domain.assistant.AssistantOwners
import com.carai.app.domain.assistant.AssistantRegistry
import com.carai.app.domain.assistant.AssistantSession
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.CloudAgent
import com.carai.app.domain.assistant.CoreAssistantHost
import com.carai.app.domain.assistant.understand.IntentWeights
import com.carai.app.domain.assistant.understand.LocalUnderstanding
import com.carai.app.domain.assistant.understand.TinyIntentModel
import com.carai.app.domain.auth.AuthInterceptor
import com.carai.app.domain.auth.AuthRepository
import com.carai.app.domain.auth.DeleteAccountUseCase
import com.carai.app.domain.auth.LoginUseCase
import com.carai.app.domain.auth.LogoutUseCase
import com.carai.app.domain.auth.RemoteAuthRepository
import com.carai.app.domain.auth.SendSmsCodeUseCase
import com.carai.app.domain.auth.TokenRefresher
import com.carai.app.domain.common.ModuleContext
import com.carai.app.domain.common.ModuleGraph
import com.carai.app.domain.community.CommunityGraph
import com.carai.app.domain.config.AppExperiments
import com.carai.app.domain.config.Flags
import com.carai.app.domain.contract.BrowsingApi
import com.carai.app.domain.contract.CarApi
import com.carai.app.domain.contract.CommunityApi
import com.carai.app.domain.contract.MessageApi
import com.carai.app.domain.env.ApiHosts
import com.carai.app.domain.env.AppEnvironments
import com.carai.app.domain.genui.agent.LlmClient
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.domain.genui.registry.ComponentRegistry
import com.carai.app.domain.genui.registry.ModuleCard
import com.carai.app.domain.mall.MallGraph
import com.carai.app.domain.message.MessageGraph
import com.carai.app.domain.promotion.PromotionCenter
import com.carai.app.domain.promotion.RemotePromotionRepository
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.router.installAppRules
import com.carai.app.domain.service.ServiceGraph
import com.carai.app.domain.session.LogoutReason
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.SessionStore
import com.carai.app.domain.settings.SettingsRepository
import com.carai.app.domain.upload.RemoteUploadRepository
import com.carai.app.domain.upload.UploadQueue
import com.carai.app.domain.upload.UploadRepository
import com.carai.app.domain.user.UserGraph
import com.carai.app.domain.carsale.CarSaleGraph
import com.carai.app.domain.vehicle.CarGraph
import com.carai.app.domain.vehicle.VehicleManager
import com.carai.app.domain.verify.Approver
import com.carai.app.domain.verify.RemoteVerifyRepository
import com.carai.app.domain.verify.SensitiveVerifier
import com.carai.app.domain.web.AccountWebModule
import com.carai.app.domain.web.AppWebModule
import com.carai.app.domain.web.BasicWebModule
import com.carai.app.domain.web.DeviceWebModule
import com.carai.app.domain.web.MediaWebModule
import com.carai.app.domain.web.RemoteWebTicketRepository
import com.carai.app.domain.web.WebTicketRepository
import com.carai.app.domain.web.createWebApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.serialization.json.JsonObject

/** App 级配置：由宿主（pageData / BuildConfig / plist / rawfile）传入 */
data class AppConfig(
    /** 覆盖「现网」环境的接口地址；空 = 用 [AppEnvironments] 里的默认值 */
    val apiBaseUrl: String = "",
    /** 后端未就绪时用 [MockApi] 本地模拟接口 */
    val useMockApi: Boolean = true,
    /** [useMockApi] 打开时，这些业务仍然走真服务器，见 [ApiSources] */
    val realApis: Set<String> = emptySet(),
    val llm: LlmConfig = LlmConfig("", "", ""),
    /** 调试包：可切环境、打 body 日志、显示调试面板 */
    val debug: Boolean = true,
    /** 业务接口的 AK / SK，签名见 [ApiHosts]；空 = 不签名 */
    val apiAccessKey: String = "",
    val apiSecretKey: String = "",
)

/**
 * App 的依赖容器（手写 DI）：公共设施（登录态、环境、网络、远程配置、助手、网页）+ 业务模块清单。
 *
 * 业务的 Repository / UseCase 不写在这里，写在各模块自己的 `XxxGraph`（见 [ModuleGraph]），页面里 `graph.community.xxx`。
 * 新增一个业务模块：写 `XxxGraph` → 在「业务模块」一节加一行 → 加进 [modules]。
 *
 * @param pageSkills 需要认识页面的助手技能（打开页面、扫码），由 ui 层提供，第一次用到助手时才创建
 */
class AppGraph(val core: CoreGraph, val config: AppConfig, private val pageSkills: () -> List<AssistantSkill> = { emptyList() }) {
    val clock get() = core.clock

    init {
        // 合规：确认用户已同意隐私协议之前不采集埋点，见 [Telemetry]
        core.tracker.enabled = false
        core.currentUserId = { sessionManager.current?.user?.id }
        core.httpLogOptions = { httpDebug.options() }
        core.tracer.allowed = { core.tracker.enabled }
        core.tracer.samplePercent = { remoteConfig[Flags.TRACE_PERCENT] }
        core.hosts.allowSkipVerify = config.debug
        core.hosts.skipAll = { httpDebug.skipTlsVerify }
        ApiHosts.rules(config, core.serverClock).forEach(core.hosts::add)
    }

    // ---- 全局状态 ----
    val sessionManager by lazy { SessionManager(SessionStore(core.secure, core.kv(KvIds.SESSION)), core.clock) }
    val settings by lazy { SettingsRepository(core.kv(KvIds.SETTINGS)) }

    /** 协议同意状态（隐私、控车、社区） */
    val agreements by lazy { AgreementManager(core.kv(KvIds.SETTINGS), core.accounts) }

    /** 环境管理（现网 / 镜像 / 预发布）；切换后接口地址立即生效，并清理登录态和业务缓存 */
    val env: EnvironmentManager by lazy {
        EnvironmentManager(core.kv(KvIds.SETTINGS), AppEnvironments.all(config.apiBaseUrl), EnvIds.PROD, switchable = config.debug).also {
            it.addListener { _, _ ->
                sessionManager.logout(LogoutReason.ENV_CHANGED)
                dropBusinessData()
            }
        }
    }

    /** 换了服务器：缓存、排队的操作和上传都是原来那边的 */
    private fun dropBusinessData() {
        core.cache.clear()
        core.offline.clear()
        uploads.clear()
    }

    // ---- 网络 ----
    /** 哪些业务走真服务器、哪些走 Mock */
    val apiSources by lazy { ApiSources(core.kv(KvIds.SETTINGS), config, core.httpEngine) { MockApi.install(MockHttpEngine(latencyMs = 300), core.clock) } }

    /** 这个业务现在用的是不是 Mock，页面上的提示用。名字见 [MockApi.install] */
    fun usesMock(business: String): Boolean = apiSources.isMock(business)

    /** 请求日志、跳过证书校验的开关（调试面板里改） */
    val httpDebug by lazy { HttpDebugSettings(core.kv(KvIds.SETTINGS), config.debug) }

    /** 业务接口客户端：存缓存（带 HttpCache.STORE 时）→ 公共头 → 登录态（自动换令牌）→ 并发去重 → 耗时 → 崩溃轨迹 → 校准服务器时间 → 重试 → 追踪 → 日志 */
    val apiClient: HttpClient by lazy {
        val refresher = TokenRefresher(sessionManager) { authRepository.refresh(it) }
        apiClient(AuthInterceptor(sessionManager, core.clock, refresher, ::isBusinessApi))
    }

    private fun isBusinessApi(url: String) = Url.host(url) == Url.host(env.current.value.apiBaseUrl)

    /** 不带登录态：换令牌用 */
    private val plainClient: HttpClient by lazy { apiClient(null) }

    private fun apiClient(auth: AuthInterceptor?): HttpClient = core.httpClient(
        config = HttpConfig(baseUrlProvider = { env.current.value.apiBaseUrl }),
        interceptors = listOfNotNull(
            HttpCacheInterceptor(core.cache.namespace("http", perUser = true), varyBy = { core.i18n.acceptLanguage }),
            HeadersInterceptor { commonHeaders() },
            auth,
            DedupeInterceptor(),
            PerfHttpInterceptor(core.perf, core.clock),
            CrashHttpInterceptor(core.crash),
            ServerTimeInterceptor(core.serverClock, core.clock, ::isBusinessApi),
            RetryInterceptor(),
            TraceInterceptor(::isBusinessApi),
        ),
        engine = if (config.debug) OfflineSimulator(core.network, apiSources.engine) else apiSources.engine,
    )

    /** 大模型客户端：绝对 URL、长超时；对话内容不打日志 */
    val llmClient: HttpClient by lazy {
        core.httpClient(HttpConfig(timeoutSeconds = 90), logOptions = { httpDebug.options().copy(body = false) })
    }

    // ---- 远程配置、升级、推送、长连接 ----
    /** 远程配置与功能开关，配置项在 [Flags] */
    val remoteConfig: RemoteConfig by lazy {
        RemoteConfig(core.kv(KvIds.SETTINGS), core.clock, overridable = config.debug, configBase()) { apiClient.get<ApiEnvelope<JsonObject>>("/app/config").unwrap() }
    }

    /** 灰度实验，登记在 [AppExperiments] */
    val experiments: Experiments by lazy {
        Experiments(remoteConfig, core.device, core.serverClock, core.tracker, sessionManager.state.map { it?.user?.id }, core.lifecycle.foreground) { sessionManager.current?.user?.id }
    }

    private fun configBase() = when (core.launchGuard.mode.value) {
        LaunchMode.NORMAL -> ConfigBase.LATEST
        LaunchMode.VERIFIED_CONFIG -> ConfigBase.VERIFIED
        LaunchMode.SAFE -> ConfigBase.DEFAULTS
    }

    val updates: UpdateChecker by lazy { UpdateChecker(core.kv(KvIds.SETTINGS), core.clock, core.device.appVersion) }

    /** 车况等实时消息；地址由当前环境的接口地址推出（https → wss，路径 /realtime） */
    val socket: SocketClient by lazy {
        SocketClient(
            core.socketEngine,
            session = combine(sessionManager.state, remoteConfig.flow(Flags.REALTIME)) { s, on -> s?.user?.id?.takeIf { on && !usesMock(MockApi.AUTH) } },
            core.lifecycle, core.network,
        ) {
            sessionManager.token?.let { SocketRequest(env.current.value.apiBaseUrl.replaceFirst("http", "ws") + "/realtime", mapOf("Authorization" to "Bearer $it")) }
        }
    }

    /** 搜索历史，按业务区分 */
    fun searchHistory(scene: String): RecentList = core.recent("search.$scene")

    val authRepository: AuthRepository by lazy { RemoteAuthRepository(apiClient, core.clock, plainClient) }
    val uploadRepository: UploadRepository by lazy { RemoteUploadRepository(apiClient) }
    /** 离开页面、断网、杀进程后还要继续的图片上传 */
    val uploads by lazy { UploadQueue(uploadRepository, core.kv(KvIds.OFFLINE), core.keptFiles, core.network, core.clock) { core.currentUserId() } }

    /** 高风险操作（控车、含控车的场景）前在手机上验证本人，见 docs/modules/verify.md */
    val approver by lazy { Approver(core.biometric, core.clock) }

    /** 敏感操作前向服务端证明是本人（指纹签名或短信），页面里用 `rememberVerify(graph)`，见 docs/modules/verify.md */
    val verifier by lazy {
        val user = sessionManager.state.map { it?.user?.id }.distinctUntilChanged()
        SensitiveVerifier(RemoteVerifyRepository(apiClient), core.deviceKeys, core.secure, { core.device.deviceModel }, user) { sessionManager.current?.user?.id }
    }

    /** 开屏广告和首页弹窗，见 docs/modules/promotion.md */
    val promotions by lazy {
        val files = core.httpClient(HttpConfig())
        PromotionCenter(RemotePromotionRepository(apiClient), core.kv(KvIds.DEFAULT), core.files, core.serverClock) { url, path -> files.download(url, path) }
    }

    // ---- 业务模块 ----
    // 模块之间不能直接引用，要用别的模块就把它的对外接口传进构造函数（docs/guide/module-interaction.md）
    private val ctx by lazy { ModuleContext(core, apiClient, sessionManager, env, uploadRepository, uploads) }
    val message by lazy { MessageGraph(ctx) }
    val car by lazy { CarGraph(ctx, messageApi, remoteConfig.flow(Flags.UNLOCK_NOTICE)) }
    val service by lazy { ServiceGraph(ctx, carApi) }
    val community by lazy { CommunityGraph(ctx, messageApi, browsingApi) }
    val user by lazy { UserGraph(ctx) }
    val mall by lazy { MallGraph(ctx, messageApi) }
    val carSale by lazy { CarSaleGraph(ctx) }

    /** 助手技能按这个顺序登记，说法重复时排在前面的优先 */
    private val modules: List<ModuleGraph> by lazy { listOf(car, service, community, user, mall, message, carSale) }

    /** 车库 / 车况 / 控车：全局状态，爱车模块和组装代码用；别的模块用 [carApi] */
    val vehicles: VehicleManager get() = car.vehicles

    /** 红点，位置见 [AppBadges] */
    val badges: BadgeTree by lazy {
        sessionManager.addListener { core.seen.onUserChanged() }
        BadgeTree(core.seen).also { it.registerBadges(this) }
    }

    // ---- 模块对外接口 ----
    val carApi: CarApi get() = car.api
    val messageApi: MessageApi get() = message.api
    val communityApi: CommunityApi get() = community.api
    val browsingApi: BrowsingApi get() = user.browsingApi

    // ---- 助手 ----
    /**
     * 助手的功能表。业务模块写一个 `XxxSkill`，登记在自己的 [ModuleGraph.skills]，本地识别、大模型、卡片按钮就都能用；
     * 需要知道页面的功能排在最后，见 [pageSkills]。登记会创建所有模块的技能，所以启动时不要碰它。
     */
    val assistant: AssistantRegistry by lazy {
        AssistantRegistry().also {
            modules.forEach { m -> it.register(*m.skills.toTypedArray()) }
            it.register(AppSkill(core, remoteConfig, updates, it))
            it.register(*pageSkills().toTypedArray())
        }
    }

    /** 业务模块的卡片组件，调试面板用它们的示例 */
    val moduleCards: List<ModuleCard> get() = modules.flatMap { it.cards }

    /** 助手的卡片能用哪些组件。控车由确认卡片负责，不给演示用的控车面板 */
    val cardComponents: ComponentRegistry by lazy { ComponentRegistry.default().without("VehicleControlPanel") + moduleCards }

    /** 模型约 300 KB，第一次用到助手时才解析 */
    val assistantUnderstanding by lazy { LocalUnderstanding(assistant, TinyIntentModel(IntentWeights.bundled())) }

    /** 助手的对话属于谁。权限只看当前这辆车 */
    private val assistantOwners by lazy {
        AssistantOwners(merge(sessionManager.state, vehicles.garage)) {
            val s = sessionManager.current
            val car = vehicles.garage.value.current?.takeIf { s != null }
            AssistantOwner(s?.user?.id, s?.loginId, car?.vin, car?.let(vehicles::accessOf).orEmpty())
        }
    }

    /** 助手上次的对话。每次会话一个；启动任务也用一个来清理 */
    internal fun assistantHistory() = AssistantHistory(core.accounts, core.clock, { cardComponents }, assistantOwners)

    /** 新开一次助手会话，由页面持有 */
    fun assistantSession(): AssistantSession {
        val host = CoreAssistantHost(core, approver)
        val cloud = CloudAgent(LlmClient(config.llm, llmClient, core.breakers["assistant_cloud", LlmClient.BREAKER]), assistant, cardComponents, core.clock, { remoteConfig[Flags.CLOUD_CARDS] }, assistantOwners.now) { f -> core.router.meets(f.requires) }
        return AssistantSession(assistant, assistantUnderstanding, { cloud.takeIf { config.llm.isValid && settings.cloudAssistant.value && remoteConfig[Flags.CLOUD_ASSISTANT] } }, host, core.clock, AssistantHabits(core.accounts), assistantHistory(), assistantOwners, cardComponents)
    }

    // ---- 网页 ----
    val webTicketRepository: WebTicketRepository by lazy { RemoteWebTicketRepository(apiClient) }

    /** 网页（H5）能力：各模块的方法登记在 [ModuleGraph.webModules]，权限由域名规则和入口决定，见 docs/modules/web.md */
    val web: WebApi by lazy {
        createWebApi(
            { remoteConfig[Flags.WEB_SITES] },
            BasicWebModule(core), DeviceWebModule(core), AppWebModule(core),
            AccountWebModule(core, sessionManager, webTicketRepository), MediaWebModule(core, sessionManager, uploadRepository),
            *modules.flatMap { it.webModules }.toTypedArray(),
        ).apply {
            addCallInterceptor { c -> core.crash.breadcrumb("web", "${c.site.name} ${c.method}"); null }
        }
    }

    // ---- 登录 ----
    val sendSmsCode get() = SendSmsCodeUseCase(authRepository)
    val login get() = LoginUseCase(authRepository, sessionManager)
    val logout get() = LogoutUseCase(sessionManager)
    val deleteAccount get() = DeleteAccountUseCase(authRepository, sessionManager, settings, uploads, verifier, core)

    private var started = false
    private val telemetry by lazy { Telemetry(core, sessionManager, agreements, env) { HttpCrashUploader(apiClient) } }

    /**
     * App 启动后（首个页面渲染完成、原生 Module 可用时）调用一次：
     * 路由前置条件（登录 / 协议 / 绑车）、埋点和崩溃上报（[Telemetry]）、换账号时清理数据。由 shared-ui-kuikly 的 AppRuntime / AppPage 自动调用。
     */
    fun onAppStart(pages: GuardPages) {
        if (started) return
        started = true
        apiSources.checkChanged { loginChanged ->
            if (loginChanged) sessionManager.logout(LogoutReason.ENV_CHANGED)
            dropBusinessData()
        }
        core.router.installAppRules(pages, sessionManager, agreements) { carApi }
        modules.flatMap { it.offlineHandlers }.forEach(core.offline::register)
        telemetry.start()
        var uid = core.currentUserId()
        sessionManager.addListener { s ->
            val next = s?.user?.id
            if (next == uid) return@addListener
            uid = next
            core.cache.clearUserData()
            // 重新登录后继续提交该用户离线时留下的操作
            core.offline.wake()
            uploads.wake()
        }
    }

    /** 登记启动任务，由 AppRuntime 在宿主启动时调用一次，之后按拉起原因执行（docs/modules/startup.md） */
    fun registerStartupTasks() {
        core.startup.awaitPrivacy = { agreements.changes.first { agreements.isAccepted(Agreements.PRIVACY) } }
        core.startup.onHealthy = { remoteConfig.markVerified() }
        core.startup.register(commonStartupTasks() + modules.flatMap { it.startupTasks })
    }

    private fun commonHeaders(): Map<String, String> {
        val d = core.device
        return buildMap {
            put("User-Agent", d.userAgent)
            put("X-Platform", d.platformName)
            put("X-OS-Version", d.osVersion)
            put("X-App-Version", d.appVersion)
            put("X-App-Build", d.versionCode.toString())
            put("X-Channel", d.channel)
            put("Accept-Language", core.i18n.acceptLanguage)
            // 设备标识属于个人信息，同意隐私协议后才带
            if (agreements.isAccepted(Agreements.PRIVACY)) put("X-Device-Id", d.deviceId)
        }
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
