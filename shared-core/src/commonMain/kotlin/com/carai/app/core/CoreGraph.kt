package com.carai.app.core

import com.carai.app.core.widget.FakeHomeWidgetService
import com.carai.app.core.widget.HomeWidgetService
import com.carai.app.core.biometric.FakeDeviceKeyService
import com.carai.app.core.biometric.DeviceKeyService
import com.carai.app.core.share.FakeShareService
import com.carai.app.core.share.ShareManager
import com.carai.app.core.share.ShareService
import com.carai.app.core.audio.FakeAudioEngine
import com.carai.app.core.audio.AudioEngine
import com.carai.app.core.audio.AudioPlayer
import com.carai.app.core.audio.AudioRecorder
import com.carai.app.core.storage.FakeStorageService
import com.carai.app.core.storage.StorageService
import com.carai.app.core.lifecycle.AppLifecycle
import com.carai.app.core.crypto.CipherService
import com.carai.app.core.crypto.Crypto
import com.carai.app.core.crypto.UnsupportedCipherService
import com.carai.app.core.json.AppJson
import com.carai.app.core.location.FakeLocationProvider
import com.carai.app.core.location.LocationProvider
import com.carai.app.core.location.LocationService
import com.carai.app.core.log.ConsoleLogSink
import com.carai.app.core.log.FileLogSink
import com.carai.app.core.log.Log
import com.carai.app.core.log.LogLevel
import com.carai.app.core.log.LogSink
import com.carai.app.core.log.MemoryLogSink
import com.carai.app.core.net.HostRules
import com.carai.app.core.net.HostRulesInterceptor
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpLogOptions
import com.carai.app.core.net.Interceptor
import com.carai.app.core.net.LoggingInterceptor
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.permission.FakePermissionService
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.permission.PermissionService
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.FakeSystemService
import com.carai.app.core.platform.PlatformServices
import com.carai.app.core.platform.SystemService
import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.NativePages
import com.carai.app.core.router.Navigator
import com.carai.app.core.router.RecordingNavigator
import com.carai.app.core.router.RouteParams
import com.carai.app.core.startup.Startup
import com.carai.app.core.storage.FileSystem
import com.carai.app.core.storage.InMemoryFileSystem
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.KeyValueStoreFactory
import com.carai.app.core.storage.KvIds
import com.carai.app.core.storage.StorageManager
import com.carai.app.core.theme.ThemeManager
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.ServerClock
import com.carai.app.core.time.SystemClock
import com.carai.app.core.trace.Tracer
import com.carai.app.core.tracker.LogTrackerProvider
import com.carai.app.core.tracker.Tracker
import com.carai.app.core.tracker.TrackerProvider
import com.carai.app.core.biometric.BiometricAuth
import com.carai.app.core.biometric.BiometricService
import com.carai.app.core.biometric.FakeBiometricService
import com.carai.app.core.cache.CacheStore
import com.carai.app.core.event.EventBus
import com.carai.app.core.media.FakeMediaPicker
import com.carai.app.core.media.MediaPicker
import com.carai.app.core.media.MediaService
import com.carai.app.core.crash.CrashLogSink
import com.carai.app.core.crash.CrashReporter
import com.carai.app.core.crash.CrashSink
import com.carai.app.core.crash.CrashTrackerProvider
import com.carai.app.core.i18n.I18n
import com.carai.app.core.net.NetworkMonitor
import com.carai.app.core.net.ResumableDownloader
import com.carai.app.core.net.socket.FakeSocketEngine
import com.carai.app.core.net.socket.SocketEngine
import com.carai.app.core.db.Database
import com.carai.app.core.db.FakeSqlEngine
import com.carai.app.core.db.Sql
import com.carai.app.core.db.SqlEngine
import com.carai.app.core.lifecycle.MemoryPressure
import com.carai.app.core.media.FakeMediaLibrary
import com.carai.app.core.media.MediaLibrary
import com.carai.app.core.media.MediaLibraryService
import com.carai.app.core.net.CircuitBreakers
import com.carai.app.core.notify.FakeNotificationService
import com.carai.app.core.notify.NotificationService
import com.carai.app.core.notify.Notifications
import com.carai.app.core.perf.PerfMonitor
import com.carai.app.core.recent.DraftBox
import com.carai.app.core.recent.RecentList
import com.carai.app.core.scan.CodeScanner
import com.carai.app.core.scan.FakeCodeScanner
import com.carai.app.core.scan.ScanService
import com.carai.app.core.secure.InMemorySecureStore
import com.carai.app.core.secure.InstallAwareSecureStore
import com.carai.app.core.secure.SecureStore
import com.carai.app.core.offline.OfflineQueue
import com.carai.app.core.perf.ImagePrefetch
import com.carai.app.core.recent.PageRestore
import com.carai.app.core.recent.SeenRecords
import com.carai.app.core.startup.LaunchGuard
import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.KeptFiles
import com.carai.app.core.util.Ids
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/**
 * 底座能力容器（手写 DI，零反射，三端 + 鸿蒙通用）。每项能力都是「接口 + 门面」：
 *
 * | 属性 | 能力 |
 * |---|---|
 * | [memoryLog] / [fileLog] | 日志（自动脱敏，写日志用 `Logger`）：最近的在内存，INFO 以上写文件 |
 * | [kv] / [files] | MMKV 键值存储、沙盒文件 |
 * | [httpClient] | 网络（GET/POST/上传/下载，原生 OkHttp / Alamofire / 鸿蒙 http） |
 * | [router] | 路由（页面栈、拦截器、链接跳转、原生页） |
 * | [tracker] | 埋点（多通道，原生 SDK 预留） |
 * | [permissions] / [location] | 权限、定位 |
 * | [crypto] | 加解密（摘要见 Digest） |
 * | [theme] | 深浅色、主题包、字号 |
 * | [i18n] | 语言、日期数字格式、服务端文案 |
 * | [crash] | 崩溃监控、面包屑 |
 * | [network] / [offline] | 网络状态、离线写队列 |
 * | [breakers] | 熔断：一项能力连续不可用时先停一会儿 |
 * | [system] | 状态栏、系统设置、剪贴板、拨号、分享、震动、外链、网络类型 |
 * | [media] | 选图 / 拍照（已压缩） |
 * | [biometric] | 指纹 / 面容验证 |
 * | [cache] | 对象缓存（TTL、LRU、按用户隔离、离线兜底） |
 * | [recorder] / [player] | 录音、播放音频 |
 * | [share] | 分享到各渠道 |
 * | [storage] / [keptFiles] | 存储空间统计与清理 / 还要用的文件 |
 * | [events] | 页面间事件 |
 * | [lifecycle] / [memory] | App 前后台、内存压力 |
 * | [secure] | 系统级安全存储（Keystore / Keychain / 关键资产） |
 * | [notifications] | 本地通知、角标、推送令牌 |
 * | [scanner] | 扫码 |
 * | [socketEngine] | WebSocket，业务用 SocketClient |
 * | [database] | SQLite |
 * | [startup] | 启动任务编排（阶段、依赖、按拉起原因） |
 * | [perf] | 启动 / 页面 / 请求耗时 |
 * | [imagePrefetch] | 下一屏图片提前下载的预算和取消，列表组件已接好 |
 * | [tracer] | 全链路追踪：一次操作里的请求和原生调用 |
 * | [recent] / [drafts] | 搜索历史、草稿 |
 * | [seen] | 看过哪些新功能和引导，按账号记 |
 *
 * 由 AppRuntime 创建（全进程一份）；业务层的 AppGraph 持有它。
 */
class CoreGraph(private val platform: PlatformServices) {
    val json: Json = AppJson
    val clock: AppClock get() = platform.clock

    /** 服务器时间：签名、活动倒计时用；手机时间不准也对得上 */
    val serverClock: ServerClock by lazy { ServerClock(clock) }
    /** 设备与安装包信息。第一次读取时生成安装级的 deviceId，存在随卸载消失的 KV 里 */
    val device: DeviceInfo by lazy { platform.deviceInfo.copy(deviceId = installId()) }
    val httpEngine: HttpEngine get() = platform.httpEngine
    val files: FileSystem get() = platform.fileSystem
    val system: SystemService get() = platform.systemService

    /** 最近 500 条日志（调试面板 / 问题反馈） */
    val memoryLog = MemoryLogSink()

    /** 写在文件里的日志，反馈时可以附带上传；AppRuntime 启动后才开始写 */
    val fileLog = FileLogSink(files, clock)

    // 写时复制：Kuikly 线程与宿主主线程都会访问（见 docs/guide/native-page.md「线程」）
    private var kvCache: Map<String, KeyValueStore> = emptyMap()

    init {
        Log.sinks = listOfNotNull(platform.logSink ?: ConsoleLogSink, memoryLog, fileLog, CrashLogSink { crash })
    }

    /** 当前登录用户 id，由 AppGraph 提供；缓存隔离、离线队列按它区分 */
    var currentUserId: () -> String? = { null }

    /** 打开（并缓存）KV 存储实例 */
    fun kv(id: String = KvIds.DEFAULT): KeyValueStore =
        kvCache[id] ?: platform.kvFactory.open(id).also { kvCache = kvCache + (id to it) }

    /** 属于账号的数据：每个账号一个单独的存储，注销时整个清空 */
    val accounts: AccountStores = AccountStores(::kv) { currentUserId() }

    private fun installId(): String {
        val store = kv(KvIds.DEFAULT)
        return store.getString(KEY_INSTALL_ID) ?: Ids.uuid().also { store.putString(KEY_INSTALL_ID, it) }
    }

    /** 按域名的请求头（AK / 签名）和证书，启动时登记，对下面创建的所有客户端生效 */
    val hosts = HostRules()

    /** 请求日志打印什么，由 AppGraph 按包类型和调试面板的开关提供 */
    var httpLogOptions: () -> HttpLogOptions = { HttpLogOptions(LogLevel.INFO, headers = false, body = false) }

    private val downloader by lazy { ResumableDownloader(files) }

    /** 创建 HTTP 客户端；拦截器顺序即执行顺序（外层在前），最里层固定是域名规则和日志 */
    fun httpClient(
        config: HttpConfig,
        interceptors: List<Interceptor> = emptyList(),
        engine: HttpEngine = httpEngine,
        logOptions: () -> HttpLogOptions = { httpLogOptions() },
    ): HttpClient = HttpClient(engine, config, interceptors, json, listOf(HostRulesInterceptor(hosts), LoggingInterceptor(logOptions)), downloader)

    val router: AppRouter by lazy {
        AppRouter(platform.navigator, clock).also { r ->
            r.onLinkOpened = { tracker.track("link_open", mapOf("source" to it.source.id, "page" to (it.page ?: "unknown"))) }
            // 原生页面自己不接，不开始就不会留下没结束的
            r.openParams = { page -> if (NativePages.isNative(page)) emptyMap() else mapOf(RouteParams.TRACE to tracer.start("open $page").id) }
        }
    }

    val tracker: Tracker by lazy {
        Tracker(clock, listOfNotNull(platform.trackerProvider, CrashTrackerProvider { crash }, if (Log.isLoggable(LogLevel.DEBUG)) LogTrackerProvider() else null))
    }

    val permissions: PermissionManager by lazy { PermissionManager(platform.permissionService) }

    val location: LocationService by lazy { LocationService(platform.locationProvider, permissions) }

    val crypto: Crypto by lazy { Crypto(platform.cipherService) }

    val theme: ThemeManager by lazy { ThemeManager(kv(KvIds.SETTINGS), device.systemDarkMode, device.systemFontScale) }

    val media: MediaService by lazy { MediaService(platform.mediaPicker, permissions) }
    val mediaLibrary: MediaLibraryService by lazy { MediaLibraryService(platform.mediaLibrary, permissions) }
    val player: AudioPlayer by lazy { AudioPlayer(platform.audioEngine) }
    val recorder: AudioRecorder by lazy { AudioRecorder(platform.audioEngine, player, permissions, files) }

    val biometric: BiometricAuth by lazy { BiometricAuth(platform.biometricService) }
    /** 设备密钥，业务用 domain 的 `graph.verifier` */
    val deviceKeys: DeviceKeyService get() = platform.deviceKeyService
    /** 桌面小组件，见 docs/modules/widget.md */
    val homeWidgets: HomeWidgetService get() = platform.homeWidgetService

    /** 登录令牌等敏感小数据 */
    val secure: SecureStore by lazy { InstallAwareSecureStore(platform.secureStore, kv(KvIds.SECURE_MARK)) }

    val notifications: Notifications by lazy { Notifications(platform.notificationService, permissions, kv(KvIds.SETTINGS)) }

    val scanner: ScanService by lazy { ScanService(platform.codeScanner, permissions) }

    val socketEngine: SocketEngine get() = platform.socketEngine

    /** 每个库在 AppGraph 里 `by lazy` 建一次，不要重复创建 */
    fun database(name: String, migrations: List<List<Sql>>) = Database(platform.sqlEngine, name, migrations)

    val perf: PerfMonitor = PerfMonitor(clock, platform.bridgeStats) { name, params -> tracker.track(name, params) }

    /** 全链路追踪，见 docs/modules/trace.md */
    val tracer: Tracer = Tracer(clock) { tracker.track(Tracer.EVENT, it) }

    /** 启动任务编排，见 docs/modules/startup.md */
    val startup: Startup by lazy { Startup(clock, perf, launchGuard) { task, e -> crash.report(e, "startup $task") } }

    /** 连续启动失败时逐步退回，见 docs/modules/startup.md「启动自愈」 */
    val launchGuard: LaunchGuard = LaunchGuard(files) { "${device.appVersion}/${device.versionCode}" }

    val drafts: DraftBox by lazy { DraftBox(accounts, clock) }

    /** 被系统回收后回到原来的 Tab、筛选、列表位置 */
    val restore: PageRestore by lazy {
        PageRestore(accounts, clock).also { lifecycle.onLeave(it::save) }
    }

    /** 看过哪些新功能和引导 */
    val seen: SeenRecords by lazy { SeenRecords(accounts) }

    private var recentLists: Map<String, RecentList> = emptyMap()

    /** 按用途取最近使用列表（搜索历史等）；同名共用一份 */
    fun recent(name: String, max: Int = 10): RecentList =
        recentLists[name] ?: RecentList(kv(KvIds.RECENT), name, max).also { recentLists = recentLists + (name to it) }

    /** 业务数据缓存（KvIds.CACHE） */
    val cache: CacheStore by lazy { CacheStore(kv(KvIds.CACHE), clock, json) { currentUserId() } }

    /** 存储空间：按分类统计、清理 */
    val share: ShareManager by lazy { ShareManager(platform.shareService, system, media) }
    /** 还要用、不能被自动清理的文件 */
    val keptFiles: KeptFiles by lazy { KeptFiles(files) }
    val storage: StorageManager by lazy { StorageManager(platform.storageService, files, cache, fileLog) { imagePrefetch.forget() } }

    val events: EventBus = EventBus()

    /** App 前后台状态 */
    val lifecycle: AppLifecycle = AppLifecycle(clock)
    val memory: MemoryPressure = MemoryPressure()

    private val _screenReader = MutableStateFlow<Boolean?>(null)
    /** 读屏是否打开，随时会变；系统还没告诉时为 null */
    val screenReader: StateFlow<Boolean?> = _screenReader.asStateFlow()

    /** 语言、日期数字格式、服务端文案 */
    val i18n: I18n by lazy { I18n(kv(KvIds.SETTINGS), device.systemLanguage) }

    /** 网络状态 */
    val network: NetworkMonitor = NetworkMonitor()

    val breakers: CircuitBreakers by lazy {
        CircuitBreakers(clock, { network.isOnline }) { name, s ->
            tracker.track("circuit", mapOf("name" to name, "open" to s.isOpen, "reason" to s.reason, "cool_down" to s.coolDownMs))
        }
    }

    /** 图片预取的统一调度 */
    val imagePrefetch: ImagePrefetch by lazy {
        ImagePrefetch(network, memory.level, clock) { loaded, used, failed -> tracker.track("perf_prefetch", mapOf("loaded" to loaded, "used" to used, "failed" to failed)) }
    }

    /** 离线写队列 */
    val offline: OfflineQueue by lazy { OfflineQueue(kv(KvIds.OFFLINE), clock, network) { currentUserId() } }

    /** 崩溃监控 */
    val crash: CrashReporter by lazy {
        CrashReporter(kv(KvIds.CRASH), files, clock, platform.crashSink) {
            mapOf(
                "platform" to device.platformName,
                "os" to device.osVersion,
                "model" to device.deviceModel,
                "app_version" to device.appVersion,
                "build" to device.versionCode.toString(),
                "language" to i18n.language.value.tag,
                "network" to network.type.value.id,
                "trace" to tracer.records.value.lastOrNull()?.traceId.orEmpty(),
            )
        }.also { it.onFatal = launchGuard::crashed }
    }

    /**
     * 订阅系统状态（网络 / 深色 / 语言 / 字号 / 减弱动效 / 读屏 / 前后台 / 内存紧张）并分发给各能力，返回取消函数。进程级调用一次（AppRuntime.start）。
     */
    fun observeSystem(): () -> Unit = system.observe { s ->
        s.network?.let(network::update)
        s.dark?.let(theme::onSystemDarkChanged)
        s.fontScale?.let(theme::onSystemFontScaleChanged)
        s.reduceMotion?.let(theme::onSystemReduceMotionChanged)
        s.screenReader?.let { _screenReader.value = it }
        s.foreground?.let(lifecycle::update)
        s.memory?.let(memory::update)
        s.language?.let(i18n::onSystemLanguageChanged)
    }

    companion object {
        private const val KEY_INSTALL_ID = "install_id"

        /** 单测 / 预览用：内存 KV、Mock 网络、假权限 / 定位 */
        fun forTest(
            httpEngine: HttpEngine = MockHttpEngine(),
            kvFactory: KeyValueStoreFactory = InMemoryKeyValueStoreFactory(),
            clock: AppClock = SystemClock,
            deviceInfo: DeviceInfo = DeviceInfo(),
            logSink: LogSink? = ConsoleLogSink,
            fileSystem: FileSystem = InMemoryFileSystem(),
            navigator: Navigator = RecordingNavigator(),
            trackerProvider: TrackerProvider? = null,
            permissionService: PermissionService = FakePermissionService(),
            locationProvider: LocationProvider = FakeLocationProvider(),
            cipherService: CipherService = UnsupportedCipherService,
            systemService: SystemService = FakeSystemService(),
            mediaPicker: MediaPicker = FakeMediaPicker(),
            mediaLibrary: MediaLibrary? = FakeMediaLibrary(),
            biometricService: BiometricService = FakeBiometricService(),
            crashSink: CrashSink? = null,
            secureStore: SecureStore = InMemorySecureStore(),
            notificationService: NotificationService = FakeNotificationService(),
            codeScanner: CodeScanner = FakeCodeScanner(),
            socketEngine: SocketEngine = FakeSocketEngine(),
            sqlEngine: SqlEngine = FakeSqlEngine(),
            storageService: StorageService = FakeStorageService(),
            audioEngine: AudioEngine = FakeAudioEngine(),
            shareService: ShareService = FakeShareService(),
            deviceKeyService: DeviceKeyService = FakeDeviceKeyService(),
            homeWidgetService: HomeWidgetService = FakeHomeWidgetService(),
        ): CoreGraph = CoreGraph(object : PlatformServices {
            override val httpEngine = httpEngine
            override val kvFactory = kvFactory
            override val fileSystem = fileSystem
            override val logSink = logSink
            override val deviceInfo = deviceInfo
            override val clock = clock
            override val navigator = navigator
            override val trackerProvider = trackerProvider
            override val permissionService = permissionService
            override val locationProvider = locationProvider
            override val cipherService = cipherService
            override val systemService = systemService
            override val mediaPicker = mediaPicker
            override val mediaLibrary = mediaLibrary
            override val biometricService = biometricService
            override val crashSink = crashSink
            override val secureStore = secureStore
            override val notificationService = notificationService
            override val codeScanner = codeScanner
            override val socketEngine = socketEngine
            override val sqlEngine = sqlEngine
            override val homeWidgetService = homeWidgetService
            override val deviceKeyService = deviceKeyService
            override val shareService = shareService
            override val audioEngine = audioEngine
            override val storageService = storageService
        })
    }
}
