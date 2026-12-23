package com.carai.app.core

import com.carai.app.core.lifecycle.AppLifecycle
import com.carai.app.core.crypto.CipherService
import com.carai.app.core.crypto.Crypto
import com.carai.app.core.crypto.UnsupportedCipherService
import com.carai.app.core.json.AppJson
import com.carai.app.core.location.FakeLocationProvider
import com.carai.app.core.location.LocationProvider
import com.carai.app.core.location.LocationService
import com.carai.app.core.log.ConsoleLogSink
import com.carai.app.core.log.Log
import com.carai.app.core.log.LogSink
import com.carai.app.core.log.MemoryLogSink
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.Interceptor
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.permission.FakePermissionService
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.permission.PermissionService
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.FakeSystemService
import com.carai.app.core.platform.PlatformServices
import com.carai.app.core.platform.SystemService
import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.Navigator
import com.carai.app.core.router.RecordingNavigator
import com.carai.app.core.storage.FileSystem
import com.carai.app.core.storage.InMemoryFileSystem
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.KeyValueStoreFactory
import com.carai.app.core.storage.KvIds
import com.carai.app.core.theme.ThemeManager
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.SystemClock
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
import com.carai.app.core.offline.OfflineQueue
import kotlinx.serialization.json.Json

/**
 * 底座能力容器（手写 DI，零反射，三端 + 鸿蒙通用）。每项能力都是「接口 + 门面」：
 *
 * | 属性 | 能力 |
 * |---|---|
 * | [log] / [memoryLog] | 日志（自动脱敏）、内存日志 |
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
 * | [system] | 状态栏、系统设置、剪贴板、拨号、分享、震动、外链、网络类型 |
 * | [media] | 选图 / 拍照（已压缩） |
 * | [biometric] | 指纹 / 面容验证 |
 * | [cache] | 对象缓存（TTL、LRU、按用户隔离、离线兜底） |
 * | [events] | 页面间事件 |
 * | [lifecycle] | App 前后台 |
 *
 * 由 AppRuntime 创建（全进程一份）；业务层的 AppGraph 持有它。
 */
class CoreGraph(private val platform: PlatformServices) {
    val json: Json = AppJson
    val clock: AppClock get() = platform.clock
    val device: DeviceInfo get() = platform.deviceInfo
    val httpEngine: HttpEngine get() = platform.httpEngine
    val files: FileSystem get() = platform.fileSystem
    val system: SystemService get() = platform.systemService

    /** 最近 500 条日志（调试面板 / 问题反馈） */
    val memoryLog = MemoryLogSink()

    // 写时复制：Kuikly 线程与宿主主线程都会访问（见 docs/guide/native-page.md「线程」）
    private var kvCache: Map<String, KeyValueStore> = emptyMap()

    init {
        Log.sinks = listOfNotNull(platform.logSink ?: ConsoleLogSink, memoryLog, CrashLogSink { crash })
    }

    /** 当前登录用户 id，由 AppGraph 提供；缓存隔离、离线队列按它区分 */
    var currentUserId: () -> String? = { null }

    /** 打开（并缓存）KV 存储实例 */
    fun kv(id: String = KvIds.DEFAULT): KeyValueStore =
        kvCache[id] ?: platform.kvFactory.open(id).also { kvCache = kvCache + (id to it) }

    /** 创建 HTTP 客户端；拦截器顺序即执行顺序（外层在前） */
    fun httpClient(config: HttpConfig, interceptors: List<Interceptor> = emptyList()): HttpClient =
        HttpClient(httpEngine, config, interceptors, json)

    val router: AppRouter by lazy {
        AppRouter(platform.navigator, clock).also { r ->
            r.onLinkOpened = { tracker.track("link_open", mapOf("source" to it.source.id, "page" to (it.page ?: "unknown"))) }
        }
    }

    val tracker: Tracker by lazy {
        Tracker(clock, listOfNotNull(platform.trackerProvider, CrashTrackerProvider { crash }, if (Log.isLoggable(com.carai.app.core.log.LogLevel.DEBUG)) LogTrackerProvider() else null))
    }

    val permissions: PermissionManager by lazy { PermissionManager(platform.permissionService) }

    val location: LocationService by lazy { LocationService(platform.locationProvider, permissions) }

    val crypto: Crypto by lazy { Crypto(platform.cipherService) }

    val theme: ThemeManager by lazy { ThemeManager(kv(KvIds.SETTINGS), device.systemDarkMode, device.systemFontScale) }

    val media: MediaService by lazy { MediaService(platform.mediaPicker, permissions) }

    val biometric: BiometricAuth by lazy { BiometricAuth(platform.biometricService) }

    /** 业务数据缓存（KvIds.CACHE） */
    val cache: CacheStore by lazy { CacheStore(kv(KvIds.CACHE), clock, json) { currentUserId() } }

    val events: EventBus = EventBus()

    /** App 前后台状态 */
    val lifecycle: AppLifecycle = AppLifecycle(clock)

    /** 语言、日期数字格式、服务端文案 */
    val i18n: I18n by lazy { I18n(kv(KvIds.SETTINGS), device.systemLanguage) }

    /** 网络状态 */
    val network: NetworkMonitor = NetworkMonitor()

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
                "language" to i18n.language.value.tag,
                "network" to network.type.value.id,
            )
        }
    }

    /**
     * 订阅系统状态（网络 / 深色 / 语言 / 字号 / 减弱动效 / 前后台）并分发给各能力，返回取消函数。进程级调用一次（AppRuntime.start）。
     */
    fun observeSystem(): () -> Unit = system.observe { s ->
        s.network?.let(network::update)
        s.dark?.let(theme::onSystemDarkChanged)
        s.fontScale?.let(theme::onSystemFontScaleChanged)
        s.reduceMotion?.let(theme::onSystemReduceMotionChanged)
        s.foreground?.let(lifecycle::update)
        s.language?.let(i18n::onSystemLanguageChanged)
    }

    companion object {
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
            biometricService: BiometricService = FakeBiometricService(),
            crashSink: CrashSink? = null,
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
            override val biometricService = biometricService
            override val crashSink = crashSink
        })
    }
}
