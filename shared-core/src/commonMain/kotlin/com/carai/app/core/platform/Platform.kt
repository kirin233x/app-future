package com.carai.app.core.platform

import com.carai.app.core.crypto.CipherService
import com.carai.app.core.i18n.i18n
import com.carai.app.core.lifecycle.MemoryLevel
import com.carai.app.core.location.LocationProvider
import com.carai.app.core.log.LogSink
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.permission.PermissionService
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.router.Navigator
import com.carai.app.core.storage.FileSystem
import com.carai.app.core.storage.KeyValueStoreFactory
import com.carai.app.core.time.AppClock
import com.carai.app.core.tracker.TrackerProvider

enum class PlatformType { ANDROID, IOS, OHOS, UNKNOWN }

/** 设备 / App 信息（Kuikly 页面里由 pageData 填充） */
data class DeviceInfo(
    val platform: PlatformType = PlatformType.UNKNOWN,
    val osVersion: String = "",
    val appVersion: String = "",
    val deviceModel: String = "",
    /** 逻辑像素（dp / pt / vp） */
    val screenWidth: Float = 0f,
    val screenHeight: Float = 0f,
    /** 宿主启动时系统是否为深色模式 */
    val systemDarkMode: Boolean = false,
    /** 宿主启动时的系统语言（BCP-47，如 zh-Hans-CN、en-US） */
    val systemLanguage: String = "",
    /** 宿主启动时的系统字号倍率 */
    val systemFontScale: Float = 1f,
    /** 构建号（Android versionCode、iOS CFBundleVersion、鸿蒙 versionCode）：同一个版本号打多次包时用它区分 */
    val versionCode: Long = 0,
    /** 手机品牌，如 Xiaomi、Apple、HUAWEI */
    val brand: String = "",
    /** 安装包渠道，如 appstore、xiaomi；空 = 没有配置 */
    val channel: String = "",
    /** 安装级标识：App 自己生成的随机串，卸载重装后会变，不含任何硬件信息。由 CoreGraph 填充 */
    val deviceId: String = "",
) {
    val platformName: String
        get() = when (platform) {
            PlatformType.ANDROID -> "Android"
            PlatformType.IOS -> "iOS"
            PlatformType.OHOS -> "HarmonyOS"
            PlatformType.UNKNOWN -> "Unknown"
        }

    /** 请求头 User-Agent：`CarAI/0.1.0 (Android 14; Xiaomi 14; build 1; xiaomi)`。只含 ASCII，否则部分网络库会报错 */
    val userAgent: String
        get() {
            val details = listOf("$platformName $osVersion".trim(), deviceModel, "build $versionCode", channel).filter { it.isNotBlank() }
            return "CarAI/${appVersion.ifBlank { "0" }} (${details.joinToString("; ")})".filter { it in ' '..'~' }
        }
}

/** 网络类型 */
enum class NetworkType(val id: String) {
    WIFI("wifi"), CELLULAR("cellular"), ETHERNET("ethernet"), NONE("none"), UNKNOWN("unknown");

    val isOnline: Boolean get() = this != NONE

    companion object {
        fun of(id: String?): NetworkType = entries.firstOrNull { it.id == id } ?: UNKNOWN
    }
}

/** 会在 App 运行期间变化的系统状态；字段为 null 表示这次没有带上（保持原值） */
data class SystemState(
    val network: NetworkType? = null,
    val dark: Boolean? = null,
    val language: String? = null,
    val fontScale: Float? = null,
    /** 系统的「减弱动态效果 / 移除动画」 */
    val reduceMotion: Boolean? = null,
    /** 读屏（TalkBack、旁白、屏幕朗读）是否打开 */
    val screenReader: Boolean? = null,
    /** App 是否在前台 */
    val foreground: Boolean? = null,
    /** 系统提醒内存紧张；是事件不是状态，同一级可以连续来 */
    val memory: MemoryLevel? = null,
)

/** 震动反馈类型（控车成功 / 失败、长按、选择） */
enum class HapticType(val id: String) { LIGHT("light"), MEDIUM("medium"), HEAVY("heavy"), SUCCESS("success"), WARNING("warning"), ERROR("error"), SELECTION("selection") }

/** 页面方向 */
enum class ScreenOrientation(val id: String) {
    /** 宿主默认策略：直板手机竖屏，折叠屏展开、平板跟随系统 */
    AUTO("auto"),
    /** 横屏，可左右翻转（全屏视频） */
    LANDSCAPE("landscape"),
    PORTRAIT("portrait"),
}

/** 桌面快捷方式。[link] 是点击后打开的 `carai://` 链接，按外部链接处理：只能打开 `exported = true` 的页面，不能直接执行操作 */
data class AppShortcut(val id: String, val title: String, val link: String)

/** 由宿主初始化的原生 SDK。新接一个 SDK：这里加 id → 三端 KRSystemModule 的 initSdk 加分支 → 写成启动任务 */
object NativeSdks {
    /** 系统网页内核：第一次创建网页要几百毫秒，提前加载 */
    const val WEB_ENGINE = "web_engine"
}

/** 零散的系统能力（原生 KRSystemModule） */
interface SystemService {
    /** 状态栏文字颜色：true = 深色文字（浅色背景），false = 浅色文字（深色背景） */
    fun setStatusBarDarkContent(darkContent: Boolean)
    /** 打开本 App 的系统设置页 */
    fun openAppSettings()
    fun copyToClipboard(text: String)

    /** 拨号（跳到系统拨号盘，不直接呼出，无需权限） */
    fun dial(phone: String)
    /** 震动反馈 */
    fun vibrate(type: HapticType = HapticType.LIGHT)
    /** 用外部 App / 浏览器打开链接（地图导航 scheme、http 网页）；返回是否打开成功 */
    suspend fun openUrl(url: String): Boolean
    /** 是否有 App 能打开该链接（scheme 需要在 Info.plist / manifest queries 声明） */
    suspend fun canOpenUrl(url: String): Boolean
    /** 当前网络类型（控车前快速判断离线） */
    suspend fun networkType(): NetworkType
    /** 长按桌面图标出现的菜单，整组替换，最多 4 个。鸿蒙只能写死在 shortcuts_config.json 里，返回 `unsupported` */
    suspend fun setShortcuts(items: List<AppShortcut>): AppResult<Unit> = unsupported()
    /** 能不能把快捷方式放到桌面上：只有部分 Android 桌面可以。不能时不要显示入口 */
    suspend fun canPinShortcut(): Boolean = false
    /** 请求放到桌面上，系统会弹窗让用户确认。成功只表示弹窗已出现，不表示用户同意了 */
    suspend fun pinShortcut(item: AppShortcut): AppResult<Unit> = unsupported()

    /**
     * 初始化一个原生 SDK，[id] 见 [NativeSdks]。什么时候初始化由启动任务决定，宿主只负责怎么初始化。
     * 宿主没有这个 SDK 时返回 `unsupported`。
     */
    suspend fun initSdk(id: String): AppResult<Unit> = unsupported()

    // 下面四个作用于当前页面 / 窗口。页面里用 uikit 的 KeepScreenOn / SecureScreen / ScreenBrightness / LockOrientation，离开时自动还原

    /** 屏幕常亮（充电大屏、导航、视频） */
    fun setKeepScreenOn(on: Boolean) {}
    /** 禁止截屏录屏，任务列表里不显示内容（数字钥匙、证件）。iOS 不能禁止截屏，只遮住任务列表里的画面 */
    fun setSecureScreen(on: Boolean) {}
    /** 屏幕亮度 0..1（出示二维码时调亮）；null = 恢复系统亮度 */
    fun setBrightness(value: Float?) {}
    fun setOrientation(orientation: ScreenOrientation) {}

    /** 订阅系统状态（网络 / 深色 / 语言 / 字号 / 减弱动效 / 前后台）：立即回调当前值，之后每次变化回调；返回取消函数 */
    fun observe(onChange: (SystemState) -> Unit): () -> Unit = {}
}

/**
 * 平台能力 SPI：shared-core 只定义接口，具体实现由上层注入。
 * - 生产：uikit 的 KuiklyPlatformServices（Kuikly Module 桥接到三端原生实现）
 * - 单测：[com.carai.app.core.CoreGraph.forTest]
 *
 * 新增一种平台能力：在这里加属性 → core 里写接口与门面 → uikit 写桥接 → 三端写原生 Module（见 docs/guide/add-native-capability.md）
 */
interface PlatformServices {
    val httpEngine: HttpEngine
    val kvFactory: KeyValueStoreFactory
    val fileSystem: FileSystem
    val logSink: LogSink?
    val deviceInfo: DeviceInfo
    val clock: AppClock
    val navigator: Navigator
    val trackerProvider: TrackerProvider?
    val permissionService: PermissionService
    val locationProvider: LocationProvider
    val cipherService: CipherService
    val systemService: SystemService
    val mediaPicker: com.carai.app.core.media.MediaPicker
    /** 直接读相册；鸿蒙没有，为 null */
    val mediaLibrary: com.carai.app.core.media.MediaLibrary?
    val biometricService: com.carai.app.core.biometric.BiometricService
    val secureStore: com.carai.app.core.secure.SecureStore
    val notificationService: com.carai.app.core.notify.NotificationService
    val codeScanner: com.carai.app.core.scan.CodeScanner
    val socketEngine: com.carai.app.core.net.socket.SocketEngine
    val sqlEngine: com.carai.app.core.db.SqlEngine
    val storageService: com.carai.app.core.storage.StorageService
    val audioEngine: com.carai.app.core.audio.AudioEngine
    val shareService: com.carai.app.core.share.ShareService
    val deviceKeyService: com.carai.app.core.biometric.DeviceKeyService
    val homeWidgetService: com.carai.app.core.widget.HomeWidgetService
    /** 崩溃上报的原生出口（Bugly / Sentry 等 SDK 适配器）；null = 没有 */
    val crashSink: com.carai.app.core.crash.CrashSink? get() = null
    /** 调用原生的次数和耗时，由通道累加 */
    val bridgeStats: com.carai.app.core.perf.BridgeStats get() = com.carai.app.core.perf.BridgeStats()
}

private fun unsupported() = AppResult.Failure(AppError.Platform("unsupported", i18n("core_unsupported")))

/** 单测用：记录调用 */
class FakeSystemService : SystemService {
    var statusBarDarkContent: Boolean? = null
    var settingsOpened = 0
    var clipboard: String? = null
    val dialed = mutableListOf<String>()
    val haptics = mutableListOf<HapticType>()
    val openedUrls = mutableListOf<String>()
    /** canOpenUrl 返回 true 的 scheme 前缀（如 "amapuri://"） */
    var installedSchemes: Set<String> = setOf("http://", "https://")
    var network: NetworkType = NetworkType.WIFI
    var shortcuts: List<AppShortcut> = emptyList()
        private set
    val pinnedShortcuts = mutableListOf<AppShortcut>()
    var isScreenKeptOn = false
        private set
    var isScreenSecure = false
        private set
    var currentBrightness: Float? = null
        private set
    var currentOrientation = ScreenOrientation.AUTO
        private set
    override suspend fun setShortcuts(items: List<AppShortcut>): AppResult<Unit> { shortcuts = items; return AppResult.Success(Unit) }
    override suspend fun canPinShortcut() = true
    override suspend fun pinShortcut(item: AppShortcut): AppResult<Unit> { pinnedShortcuts += item; return AppResult.Success(Unit) }
    override fun setKeepScreenOn(on: Boolean) { isScreenKeptOn = on }
    override fun setSecureScreen(on: Boolean) { isScreenSecure = on }
    override fun setBrightness(value: Float?) { currentBrightness = value }
    override fun setOrientation(orientation: ScreenOrientation) { currentOrientation = orientation }
    override fun setStatusBarDarkContent(darkContent: Boolean) { statusBarDarkContent = darkContent }
    override fun openAppSettings() { settingsOpened++ }
    override fun copyToClipboard(text: String) { clipboard = text }
    override fun dial(phone: String) { dialed += phone }
    override fun vibrate(type: HapticType) { haptics += type }
    override suspend fun canOpenUrl(url: String): Boolean = installedSchemes.any { url.startsWith(it) }
    override suspend fun openUrl(url: String): Boolean = canOpenUrl(url).also { if (it) openedUrls += url }
    override suspend fun networkType(): NetworkType = network
    val initializedSdks = mutableListOf<String>()
    override suspend fun initSdk(id: String): AppResult<Unit> = AppResult.Success(Unit).also { initializedSdks += id }

    private var observer: ((SystemState) -> Unit)? = null
    override fun observe(onChange: (SystemState) -> Unit): () -> Unit {
        observer = onChange
        onChange(SystemState(network = network))
        return { observer = null }
    }
    /** 模拟系统状态变化（断网、切深色…） */
    fun emit(state: SystemState) {
        state.network?.let { network = it }
        observer?.invoke(state)
    }
}
