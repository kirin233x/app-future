package com.carai.app.uikit.bridge

import com.carai.app.core.crypto.CipherService
import com.carai.app.core.location.LocationProvider
import com.carai.app.core.log.LogLevel
import com.carai.app.core.log.LogSink
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.permission.PermissionService
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformServices
import com.carai.app.core.platform.PlatformType
import com.carai.app.core.platform.SystemService
import com.carai.app.core.router.Navigator
import com.carai.app.core.storage.FileSystem
import com.carai.app.core.storage.KeyValueStoreFactory
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.SystemClock
import com.carai.app.core.tracker.TrackerProvider
import com.tencent.kuikly.core.log.KLog
import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.pager.PageData

/** 日志 → Kuikly KLog → 各端宿主的 KRLogAdapter（Logcat / NSLog / hilog） */
object KuiklyLogSink : LogSink {
    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        val msg = if (throwable != null) "$message\n${throwable.stackTraceToString()}" else message
        when (level) {
            LogLevel.ERROR -> KLog.e(tag, msg)
            LogLevel.WARN -> KLog.e(tag, "[W] $msg")
            LogLevel.INFO -> KLog.i(tag, msg)
            else -> KLog.d(tag, msg)
        }
    }
}

fun PageData.toDeviceInfo(): DeviceInfo = DeviceInfo(
    platform = when {
        isAndroid -> PlatformType.ANDROID
        isIOS -> PlatformType.IOS
        isOhOs -> PlatformType.OHOS
        else -> PlatformType.UNKNOWN
    },
    osVersion = osVersion,
    appVersion = appVersion,
    deviceModel = params.optString("deviceModel"),
    screenWidth = deviceWidth,
    screenHeight = deviceHeight,
    systemDarkMode = params.optString("isDarkMode").let { it == "1" || it == "true" },
)

/**
 * 生产环境的平台能力：全部桥接到三端原生 Module。
 * 想替换某项实现（例如埋点直接走 HTTP 上报）时，构造时传入自定义实现即可。
 */
class KuiklyPlatformServices(
    override val deviceInfo: DeviceInfo,
    override val httpEngine: HttpEngine = NativeHttpEngine(),
    override val kvFactory: KeyValueStoreFactory = KuiklyKeyValueStoreFactory(),
    override val fileSystem: FileSystem = NativeFileSystem(),
    override val logSink: LogSink? = KuiklyLogSink,
    override val clock: AppClock = SystemClock,
    override val navigator: Navigator = KuiklyNavigator(),
    override val trackerProvider: TrackerProvider? = NativeTrackerProvider(),
    override val permissionService: PermissionService = NativePermissionService(),
    override val locationProvider: LocationProvider = NativeLocationProvider(),
    override val cipherService: CipherService = NativeCipherService(),
    override val systemService: SystemService = NativeSystemService(),
) : PlatformServices

/** 页面需要注册的全部自定义 Module（BasePage.createExternalModules 使用） */
object NativeModules {
    fun create(): Map<String, Module> = mapOf(
        KvModule.MODULE_NAME to KvModule(),
        HttpModule.MODULE_NAME to HttpModule(),
        FileModule.MODULE_NAME to FileModule(),
        TrackerModule.MODULE_NAME to TrackerModule(),
        PermissionModule.MODULE_NAME to PermissionModule(),
        LocationModule.MODULE_NAME to LocationModule(),
        CryptoModule.MODULE_NAME to CryptoModule(),
        SystemModule.MODULE_NAME to SystemModule(),
    )
}
