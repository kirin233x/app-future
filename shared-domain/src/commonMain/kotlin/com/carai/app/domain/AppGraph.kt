package com.carai.app.domain

import com.carai.app.domain.message.MessageApiImpl
import com.carai.app.domain.vehicle.VehicleCarApi
import com.carai.app.domain.contract.BrowsingApi
import com.carai.app.domain.contract.CommunityApi
import com.carai.app.domain.contract.MessageApi
import com.carai.app.domain.contract.CarApi
import com.carai.app.domain.mall.ToggleProductFavoriteUseCase
import com.carai.app.domain.community.AuthorRepository
import com.carai.app.domain.contract.AuthorBlocked
import com.carai.app.domain.community.CommunityApiImpl
import com.carai.app.domain.community.DeleteCommentUseCase
import com.carai.app.domain.community.DeletePostUseCase
import com.carai.app.domain.community.PostDetailViewModel
import com.carai.app.domain.community.RemoteAuthorRepository
import com.carai.app.domain.community.ToggleFollowUseCase
import com.carai.app.domain.community.ToggleFavoriteUseCase
import com.carai.app.domain.community.Post
import com.carai.app.core.CoreGraph
import com.carai.app.core.env.EnvIds
import com.carai.app.core.env.EnvironmentManager
import com.carai.app.core.storage.KvIds
import com.carai.app.core.crash.CrashHttpInterceptor
import com.carai.app.core.crash.HttpCrashUploader
import com.carai.app.core.net.DedupeInterceptor
import com.carai.app.core.net.HeadersInterceptor
import com.carai.app.core.net.OfflineSimulator
import com.carai.app.core.net.Url
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpCacheInterceptor
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpDebugSettings
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.RetryInterceptor
import com.carai.app.core.net.ServerTimeInterceptor
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.unwrap
import com.carai.app.core.net.socket.SocketClient
import com.carai.app.core.net.socket.SocketRequest
import com.carai.app.core.config.RemoteConfig
import com.carai.app.core.perf.PerfHttpInterceptor
import com.carai.app.core.recent.RecentList
import com.carai.app.core.update.UpdateChecker
import com.carai.app.domain.agreement.AgreementManager
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.auth.AuthInterceptor
import com.carai.app.domain.auth.TokenRefresher
import com.carai.app.domain.config.Flags
import com.carai.app.domain.push.PushRegistrar
import com.carai.app.domain.realtime.RealtimeDispatcher
import com.carai.app.domain.auth.AuthRepository
import com.carai.app.domain.auth.LoginUseCase
import com.carai.app.domain.auth.LogoutUseCase
import com.carai.app.domain.auth.RemoteAuthRepository
import com.carai.app.domain.auth.SendSmsCodeUseCase
import com.carai.app.domain.charging.ChargingHistoryRepository
import com.carai.app.domain.charging.ChargingNotice
import com.carai.app.domain.charging.ChargingHistorySkill
import com.carai.app.domain.charging.RemoteChargingHistoryRepository
import com.carai.app.domain.community.CommunityRepository
import com.carai.app.domain.community.LikeHandler
import com.carai.app.domain.community.RemoteCommunityRepository
import com.carai.app.domain.community.ToggleLikeUseCase
import com.carai.app.domain.env.ApiHosts
import com.carai.app.domain.env.AppEnvironments
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.domain.benefit.BenefitRepository
import com.carai.app.domain.benefit.CouponSkill
import com.carai.app.domain.report.DrivingReportSkill
import com.carai.app.domain.benefit.RemoteBenefitRepository
import com.carai.app.domain.report.DrivingReportRepository
import com.carai.app.domain.report.RemoteDrivingReportRepository
import com.carai.app.domain.order.AddressRepository
import com.carai.app.domain.order.RemoteAddressRepository
import com.carai.app.domain.order.SaveAddressUseCase
import com.carai.app.domain.order.CancelOrderUseCase
import com.carai.app.domain.order.ConfirmReceiptUseCase
import com.carai.app.domain.order.CreateOrderUseCase
import com.carai.app.domain.ota.RemoteVehicleSoftwareRepository
import com.carai.app.domain.ota.VehicleSoftwareRepository
import com.carai.app.domain.sentry.RemoteSentryRepository
import com.carai.app.domain.sentry.SentryRepository
import com.carai.app.domain.order.OrderRepository
import com.carai.app.domain.order.OrderSkill
import com.carai.app.domain.order.RemoteOrderRepository
import com.carai.app.domain.mall.MallRepository
import com.carai.app.domain.mall.RemoteMallRepository
import com.carai.app.domain.mall.RemoteReviewRepository
import com.carai.app.domain.mall.ReviewRepository
import com.carai.app.domain.mall.SubmitReviewUseCase
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.router.installAppRules
import com.carai.app.domain.scene.RemoteSceneRepository
import com.carai.app.domain.scene.SceneRepository
import com.carai.app.domain.scene.SceneService
import com.carai.app.domain.scene.SceneSkill
import com.carai.app.domain.service.CreateBookingUseCase
import com.carai.app.domain.service.RemoteServiceRepository
import com.carai.app.domain.service.RescheduleBookingUseCase
import com.carai.app.domain.service.ServiceRepository
import com.carai.app.domain.session.LogoutReason
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.SessionStore
import com.carai.app.domain.settings.SettingsRepository
import com.carai.app.domain.user.BrowsingHistory
import com.carai.app.domain.user.RemoteUserRepository
import com.carai.app.domain.user.PointsSkill
import com.carai.app.domain.user.UpdateProfileUseCase
import com.carai.app.domain.user.UserRepository
import com.carai.app.domain.vehicle.RemoteVehicleRepository
import com.carai.app.domain.vehicle.VehicleManager
import com.carai.app.domain.assistant.AppSkill
import com.carai.app.domain.assistant.AssistantHabits
import com.carai.app.domain.assistant.AssistantRegistry
import com.carai.app.domain.assistant.AssistantSession
import com.carai.app.domain.assistant.CloudAgent
import com.carai.app.domain.assistant.CoreAssistantHost
import com.carai.app.domain.assistant.understand.IntentWeights
import com.carai.app.domain.assistant.understand.LocalUnderstanding
import com.carai.app.domain.assistant.understand.TinyIntentModel
import com.carai.app.domain.community.CommunitySkill
import com.carai.app.domain.community.AddCommentUseCase
import com.carai.app.domain.community.CreatePostUseCase
import com.carai.app.domain.feedback.FeedbackRepository
import com.carai.app.domain.feedback.FeedbackSkill
import com.carai.app.domain.feedback.RemoteFeedbackRepository
import com.carai.app.domain.feedback.SubmitFeedbackUseCase
import com.carai.app.domain.genui.agent.LlmClient
import com.carai.app.domain.message.MessageCenter
import com.carai.app.domain.message.MessageRepository
import com.carai.app.domain.message.MessageSkill
import com.carai.app.domain.message.SenderSkill
import com.carai.app.domain.message.NotificationSettings
import com.carai.app.domain.message.RemoteMessageRepository
import com.carai.app.domain.message.SyncPrefsHandler
import com.carai.app.domain.service.ServiceSkill
import com.carai.app.domain.trip.RemoteTripRepository
import com.carai.app.domain.trip.TripRepository
import com.carai.app.domain.upload.RemoteUploadRepository
import com.carai.app.domain.upload.UploadRepository
import com.carai.app.domain.vehicle.ChargeSkill
import com.carai.app.domain.vehicle.AcceptInviteUseCase
import com.carai.app.domain.vehicle.FeatureSkill
import com.carai.app.domain.vehicle.RemoteVehicleShareRepository
import com.carai.app.domain.vehicle.SaveShareUseCase
import com.carai.app.domain.vehicle.VehicleShareRepository
import com.carai.app.domain.vehicle.VehicleSkill
import com.carai.app.domain.web.AccountWebModule
import com.carai.app.domain.web.AppWebModule
import com.carai.app.domain.web.BasicWebModule
import com.carai.app.domain.web.DeviceWebModule
import com.carai.app.domain.web.RemoteWebTicketRepository
import com.carai.app.domain.vehicle.VehicleWebModule
import com.carai.app.domain.web.WebTicketRepository
import com.carai.app.domain.web.MediaWebModule
import com.carai.app.domain.web.createWebApi
import com.carai.app.core.web.WebApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.serialization.json.JsonObject

/** App 级配置：由宿主（pageData / BuildConfig / plist / rawfile）传入 */
data class AppConfig(
    /** 覆盖「现网」环境的接口地址；空 = 用 [AppEnvironments] 里的默认值 */
    val apiBaseUrl: String = "",
    /** 后端未就绪时用 [MockApi] 本地模拟接口 */
    val useMockApi: Boolean = true,
    val llm: LlmConfig = LlmConfig("", "", ""),
    /** 调试包：可切环境、打 body 日志、显示调试面板 */
    val debug: Boolean = true,
    /** 业务接口的 AK / SK，签名见 [ApiHosts]；空 = 不签名 */
    val apiAccessKey: String = "",
    val apiSecretKey: String = "",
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
        core.httpLogOptions = { httpDebug.options() }
        core.hosts.allowSkipVerify = config.debug
        core.hosts.skipAll = { httpDebug.skipTlsVerify }
        ApiHosts.rules(config, core.serverClock).forEach(core.hosts::add)
    }

    // ---- 全局状态 ----
    val sessionManager by lazy { SessionManager(SessionStore(core.secure, core.kv(KvIds.SESSION)), core.clock) }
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
    private val apiEngine: HttpEngine by lazy { if (config.useMockApi) MockApi.install(MockHttpEngine(latencyMs = 300), core.clock) else core.httpEngine }

    /** 请求日志、跳过证书校验的开关（调试面板里改） */
    val httpDebug by lazy { HttpDebugSettings(core.kv(KvIds.SETTINGS), config.debug) }

    /** 业务接口客户端：存缓存（带 HttpCache.STORE 时）→ 公共头 → 登录态（自动换令牌）→ 并发去重 → 耗时 → 崩溃轨迹 → 校准服务器时间 → 重试 → 日志 */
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
        ),
        engine = if (config.debug) OfflineSimulator(core.network, apiEngine) else apiEngine,
    )

    /** 大模型客户端：绝对 URL、长超时；对话内容不打日志 */
    val llmClient: HttpClient by lazy {
        core.httpClient(HttpConfig(timeoutSeconds = 90), logOptions = { httpDebug.options().copy(body = false) })
    }

    // ---- 远程配置、升级、推送、长连接 ----
    /** 远程配置与功能开关，配置项在 [Flags] */
    val remoteConfig: RemoteConfig by lazy {
        RemoteConfig(core.kv(KvIds.SETTINGS), core.clock, overridable = config.debug) { apiClient.get<ApiEnvelope<JsonObject>>("/app/config").unwrap() }
    }

    val updates: UpdateChecker by lazy { UpdateChecker(core.kv(KvIds.SETTINGS), core.clock, core.device.appVersion) }

    /** 车况等实时消息；地址由当前环境的接口地址推出（https → wss，路径 /realtime） */
    val socket: SocketClient by lazy {
        SocketClient(
            core.socketEngine,
            session = combine(sessionManager.state, remoteConfig.flow(Flags.REALTIME)) { s, on -> s?.user?.id?.takeIf { on && !config.useMockApi } },
            core.lifecycle, core.network,
        ) {
            sessionManager.token?.let { SocketRequest(env.current.value.apiBaseUrl.replaceFirst("http", "ws") + "/realtime", mapOf("Authorization" to "Bearer $it")) }
        }
    }

    /** 搜索历史，按业务区分 */
    fun searchHistory(scene: String): RecentList = core.recent("search.$scene")

    /** 浏览记录，只存在本机 */
    val browsing by lazy { BrowsingHistory(core.kv(), core.clock, sessionManager) }

    // ---- Repository ----
    val sceneRepository: SceneRepository by lazy { RemoteSceneRepository(apiClient) }
    /** 当前车的用车场景 */
    val scenes by lazy { SceneService(sceneRepository, vehicles) }
    val vehicleShareRepository: VehicleShareRepository by lazy { RemoteVehicleShareRepository(apiClient) }
    val authRepository: AuthRepository by lazy { RemoteAuthRepository(apiClient, core.clock, plainClient) }
    val userRepository: UserRepository by lazy { RemoteUserRepository(apiClient) }
    val communityRepository: CommunityRepository by lazy { 
        RemoteCommunityRepository(
            apiClient, core.cache,
            pendingLike = { id -> core.offline.pending(LikeHandler.mergeKey(id), Post.serializer()) },
            isBlocked = { notificationSettings.prefs.value.isBlocked(it) },
        )
    }
    val authorRepository: AuthorRepository by lazy { RemoteAuthorRepository(apiClient) }
    val mallRepository: MallRepository by lazy { RemoteMallRepository(apiClient, core.cache) }
    val orderRepository: OrderRepository by lazy { RemoteOrderRepository(apiClient) }
    val reviewRepository: ReviewRepository by lazy { RemoteReviewRepository(apiClient, isBlocked = { notificationSettings.prefs.value.isBlocked(it) }) }
    val addressRepository: AddressRepository by lazy { RemoteAddressRepository(apiClient) }
    val benefitRepository: BenefitRepository by lazy { RemoteBenefitRepository(apiClient) }
    /** 车辆系统升级；App 自己的升级是 [updates] */
    val vehicleSoftwareRepository: VehicleSoftwareRepository by lazy { RemoteVehicleSoftwareRepository(apiClient, core.clock) }
    val sentryRepository: SentryRepository by lazy { RemoteSentryRepository(apiClient) }
    val tripRepository: TripRepository by lazy { RemoteTripRepository(apiClient) }
    val chargingHistoryRepository: ChargingHistoryRepository by lazy { RemoteChargingHistoryRepository(apiClient) }
    val drivingReportRepository: DrivingReportRepository by lazy { RemoteDrivingReportRepository(apiClient) }
    val serviceRepository: ServiceRepository by lazy { RemoteServiceRepository(apiClient) }

    val messageRepository: MessageRepository by lazy { RemoteMessageRepository(apiClient) }
    val feedbackRepository: FeedbackRepository by lazy { RemoteFeedbackRepository(apiClient) }
    val uploadRepository: UploadRepository by lazy { RemoteUploadRepository(apiClient) }

    // ---- 消息与通知 ----
    /** 通知偏好：每类消息怎么收、免打扰、屏蔽的发送者 */
    val notificationSettings by lazy { NotificationSettings(messageRepository, sessionManager, core.kv(KvIds.SETTINGS), core.offline, core.clock) { core.events.post(AuthorBlocked(it)) } }

    /** 未读数与实时消息 */
    val messages by lazy { MessageCenter(messageRepository, notificationSettings, sessionManager, core.notifications, core.events, core.clock) }

    // ---- 助手 ----
    /**
     * 助手的功能表。业务模块写一个 `XxxSkill` 在这里登记，本地识别、大模型、卡片按钮就都能用；
     * 需要知道页面的功能（打开页面、扫码）由 ui 层在 `AppRuntime` 里补充登记。
     */
    val assistant: AssistantRegistry by lazy {
        AssistantRegistry().also {
            val senders = SenderSkill(messages, notificationSettings)
            it.register(
                VehicleSkill(vehicles), FeatureSkill(vehicles), SceneSkill(scenes), ChargeSkill(vehicles), ServiceSkill(serviceRepository, core.location, core.system), CommunitySkill(), FeedbackSkill(), OrderSkill(orderRepository), CouponSkill(benefitRepository, core.clock), PointsSkill(userRepository),
                DrivingReportSkill(drivingReportRepository, vehicles), ChargingHistorySkill(chargingHistoryRepository, vehicles, core.clock),
                MessageSkill(messages, notificationSettings, clock, core.notifications::isAllowed, senders), senders, AppSkill(core, remoteConfig, updates, it),
            )
        }
    }

    /** 模型约 300 KB，第一次用到助手时才解析 */
    val assistantUnderstanding by lazy { LocalUnderstanding(assistant, TinyIntentModel(IntentWeights.bundled())) }

    /** 新开一次助手会话，由页面持有 */
    fun assistantSession(): AssistantSession {
        val host = CoreAssistantHost(core)
        val cloud = CloudAgent(LlmClient(config.llm, llmClient), assistant) { f -> core.router.meets(f.requires) }
        return AssistantSession(assistant, assistantUnderstanding, { cloud.takeIf { config.llm.isValid && settings.cloudAssistant.value } }, host, core.clock, AssistantHabits(core.kv(KvIds.RECENT)) { sessionManager.current?.user?.id })
    }

    // ---- 网页 ----
    val webTicketRepository: WebTicketRepository by lazy { RemoteWebTicketRepository(apiClient) }

    /** 网页（H5）能力：方法由模块注册，权限由域名规则和入口决定，见 docs/modules/web.md */
    val web: WebApi by lazy {
        createWebApi(
            { remoteConfig[Flags.WEB_SITES] },
            BasicWebModule(core), DeviceWebModule(core), AppWebModule(core),
            AccountWebModule(core, sessionManager, webTicketRepository), VehicleWebModule(vehicles),
            MediaWebModule(core, sessionManager, uploadRepository),
        ).apply {
            addCallInterceptor { c -> core.crash.breadcrumb("web", "${c.site.name} ${c.method}"); null }
        }
    }

    // ---- 模块对外接口 ----
    // 一个模块要用另一个模块的数据或能力，只能走这里（接口在 domain/contract，规范见 docs/guide/module-interaction.md）
    val carApi: CarApi by lazy { VehicleCarApi(vehicles) }
    val messageApi: MessageApi by lazy { MessageApiImpl(messages, notificationSettings) }
    val communityApi: CommunityApi by lazy { CommunityApiImpl(authorRepository) }
    val browsingApi: BrowsingApi get() = browsing

    // ---- ViewModel ----
    // 只有复杂页面才有，由页面用 rememberViewModel 创建，规范见 docs/guide/viewmodel.md
    fun postDetailViewModel(postId: String, scope: CoroutineScope) = PostDetailViewModel(
        postId, scope, communityRepository, browsingApi, core.events, toggleLike, toggleFavorite, deletePost, addComment, deleteComment,
    )

    // ---- UseCase ----
    val saveShare get() = SaveShareUseCase(vehicleShareRepository, sessionManager, core.clock)
    val acceptInvite get() = AcceptInviteUseCase(vehicleShareRepository, vehicles)
    val createOrder get() = CreateOrderUseCase(orderRepository, core.events)
    val saveAddress get() = SaveAddressUseCase(addressRepository)
    val submitReview get() = SubmitReviewUseCase(reviewRepository, core.events)
    val confirmReceipt get() = ConfirmReceiptUseCase(orderRepository, core.events)
    val cancelOrder get() = CancelOrderUseCase(orderRepository, core.events)
    val toggleFavorite get() = ToggleFavoriteUseCase(communityRepository, core.events)
    val deletePost get() = DeletePostUseCase(communityRepository, core.events)
    val toggleFollow get() = ToggleFollowUseCase(authorRepository, core.events)
    val deleteComment get() = DeleteCommentUseCase(communityRepository, core.events)
    val addComment get() = AddCommentUseCase(communityRepository, core.events)
    val createPost get() = CreatePostUseCase(communityRepository, core.events)
    val updateProfile get() = UpdateProfileUseCase(userRepository, sessionManager)
    val submitFeedback get() = SubmitFeedbackUseCase(feedbackRepository)
    val sendSmsCode get() = SendSmsCodeUseCase(authRepository)
    val login get() = LoginUseCase(authRepository, sessionManager)
    val logout get() = LogoutUseCase(sessionManager)
    val toggleLike get() = ToggleLikeUseCase(communityRepository, core.events, core.offline)
    val toggleProductFavorite get() = ToggleProductFavoriteUseCase(mallRepository, core.events)
    val createBooking get() = CreateBookingUseCase(serviceRepository, core.clock)
    val rescheduleBooking get() = RescheduleBookingUseCase(serviceRepository, core.clock)

    private var started = false
    private var trackingReady = false

    /**
     * App 启动后（首个页面渲染完成、原生 Module 可用时）调用一次：
     * 路由前置条件（登录 / 协议 / 绑车）、埋点。由 shared-ui-kuikly 的 AppRuntime / AppPage 自动调用。
     */
    fun onAppStart(pages: GuardPages) {
        if (started) return
        started = true
        core.router.installAppRules(pages, sessionManager, agreements, carApi)
        settings.recordLaunch()
        core.offline.register(LikeHandler(communityRepository, core.events))
        core.offline.register(SyncPrefsHandler(messageRepository) { messages.refreshUnread() })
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

    /**
     * 进程级后台工作，[scope] 不随页面取消；由 AppRuntime 在宿主启动时调用一次。
     * 联网的部分都等用户同意隐私协议后才开始。
     */
    fun startBackground(scope: CoroutineScope) {
        scope.launch {
            agreements.accepted.first { agreements.isAccepted(Agreements.PRIVACY) }
            supervisorScope {
                launch { remoteConfig.refresh() }
                launch {
                    sessionManager.state.map { it?.user?.id }.distinctUntilChanged().filterNotNull().collect {
                        notificationSettings.refresh()
                        messages.refreshUnread()
                    }
                }
                launch { PushRegistrar(core.notifications, sessionManager, apiClient).run() }
                launch { RealtimeDispatcher(socket, onVehicleChanged = { vehicles.refreshStatus() }, onMessage = { messages.receive(it) }).run() }
                socket.start(this)
            }
        }
        scope.launch { ChargingNotice(vehicles, messageApi, core.notifications, core.clock).run() }
        core.lifecycle.onReturn {
            if (agreements.isAccepted(Agreements.PRIVACY)) scope.launch { remoteConfig.refresh(minIntervalMs = 30 * 60_000L) }
        }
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
