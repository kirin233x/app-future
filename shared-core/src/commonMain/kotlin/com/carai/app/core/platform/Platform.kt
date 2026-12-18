package com.carai.app.core.platform

import com.carai.app.core.crypto.CipherService
import com.carai.app.core.location.LocationProvider
import com.carai.app.core.log.LogSink
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.permission.PermissionService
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
) {
    val platformName: String
        get() = when (platform) {
            PlatformType.ANDROID -> "Android"
            PlatformType.IOS -> "iOS"
            PlatformType.OHOS -> "HarmonyOS"
            PlatformType.UNKNOWN -> "Unknown"
        }
}

/** 零散的系统能力（原生 KRSystemModule） */
interface SystemService {
    /** 状态栏文字颜色：true = 深色文字（浅色背景），false = 浅色文字（深色背景） */
    fun setStatusBarDarkContent(darkContent: Boolean)
    /** 打开本 App 的系统设置页 */
    fun openAppSettings()
    fun copyToClipboard(text: String)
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
}

/** 单测用：记录调用 */
class FakeSystemService : SystemService {
    var statusBarDarkContent: Boolean? = null
    var settingsOpened = 0
    var clipboard: String? = null
    override fun setStatusBarDarkContent(darkContent: Boolean) { statusBarDarkContent = darkContent }
    override fun openAppSettings() { settingsOpened++ }
    override fun copyToClipboard(text: String) { clipboard = text }
}
