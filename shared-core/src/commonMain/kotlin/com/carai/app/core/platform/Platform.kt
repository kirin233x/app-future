package com.carai.app.core.platform

import com.carai.app.core.kv.KeyValueStoreFactory
import com.carai.app.core.log.LogSink
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.time.AppClock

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
) {
    val platformName: String
        get() = when (platform) {
            PlatformType.ANDROID -> "Android"
            PlatformType.IOS -> "iOS"
            PlatformType.OHOS -> "HarmonyOS"
            PlatformType.UNKNOWN -> "Unknown"
        }
}

/**
 * 平台能力 SPI：shared-core 只定义接口，具体实现由上层注入。
 * - 生产：shared-ui-kuikly 的 KuiklyPlatformServices（Kuikly NetworkModule + 原生 MMKV + KLog）
 * - 单测：[com.carai.app.core.CoreGraph.forTest]
 */
interface PlatformServices {
    val httpEngine: HttpEngine
    val kvFactory: KeyValueStoreFactory
    val logSink: LogSink?
    val deviceInfo: DeviceInfo
    val clock: AppClock
}
