package com.carai.app.uikit.bridge

import com.carai.app.core.bridge.ChannelLogSink
import com.carai.app.core.bridge.ChannelPlatformServices
import com.carai.app.core.log.ConsoleLogSink
import com.carai.app.core.log.LogLevel
import com.carai.app.core.log.LogSink
import com.carai.app.core.perf.BridgeStats
import com.carai.app.core.perf.MeteredChannel
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformType
import com.tencent.kuikly.core.log.KLog
import com.tencent.kuikly.core.pager.PageData

/**
 * 生产环境的平台能力：core 的 [ChannelPlatformServices] + 按线程选路的 [RoutingChannel]，
 * 日志在 Kuikly 线程上走 KLog，其它线程走宿主通道。
 */
fun kuiklyPlatformServices(deviceInfo: DeviceInfo, bridgeStats: BridgeStats = BridgeStats()) = ChannelPlatformServices(
    channel = MeteredChannel(RoutingChannel, bridgeStats),
    bridgeStats = bridgeStats,
    deviceInfo = deviceInfo,
    logSink = RoutingLogSink,
)

/** 日志：Kuikly 线程 → KLog；其它线程 → 宿主通道（KRSystemModule.log）；都没有时打印到控制台 */
object RoutingLogSink : LogSink {
    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        if (KuiklyPlatform.isOnKuiklyThread()) {
            val msg = if (throwable != null) "$message\n${throwable.stackTraceToString()}" else message
            when (level) {
                LogLevel.ERROR -> KLog.e(tag, msg)
                LogLevel.WARN -> KLog.e(tag, "[W] $msg")
                LogLevel.INFO -> KLog.i(tag, msg)
                else -> KLog.d(tag, msg)
            }
            return
        }
        val host = RoutingChannel.hostChannel
        if (host != null) ChannelLogSink(host).log(level, tag, message, throwable)
        else ConsoleLogSink.log(level, tag, message, throwable)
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
    systemLanguage = params.optString("language"),
    systemFontScale = params.optString("fontScale").toFloatOrNull() ?: 1f,
    versionCode = params.optString("versionCode").toLongOrNull() ?: 0,
    brand = params.optString("brand"),
    channel = params.optString("channel"),
)
