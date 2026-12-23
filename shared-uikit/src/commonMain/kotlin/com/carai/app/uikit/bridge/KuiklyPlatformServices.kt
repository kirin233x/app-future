package com.carai.app.uikit.bridge

import com.carai.app.core.bridge.ChannelLogSink
import com.carai.app.core.bridge.ChannelNavigator
import com.carai.app.core.bridge.ChannelPlatformServices
import com.carai.app.core.log.ConsoleLogSink
import com.carai.app.core.log.LogLevel
import com.carai.app.core.log.LogSink
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformType
import com.carai.app.core.router.Navigator
import com.tencent.kuikly.core.log.KLog
import com.tencent.kuikly.core.module.RouterModule
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.pager.PageData

/**
 * 生产环境的平台能力：core 的 [ChannelPlatformServices] + 按线程选路的 [RoutingChannel]，
 * 日志与路由在 Kuikly 线程上走 Kuikly 自带能力（KLog / RouterModule），其它线程走宿主通道。
 */
fun kuiklyPlatformServices(deviceInfo: DeviceInfo) = ChannelPlatformServices(
    channel = RoutingChannel,
    deviceInfo = deviceInfo,
    logSink = RoutingLogSink,
    navigator = RoutingNavigator,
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

/**
 * 路由落地：Kuikly 线程 → Kuikly 自带 RouterModule；其它线程（原生页面发起）→ 宿主通道 KRSystemModule.openPage。
 * 两条路最终都到宿主的路由适配：`native/` 前缀开原生页面，其余新开一个 Kuikly 容器。
 */
object RoutingNavigator : Navigator {
    override fun open(page: String, params: Map<String, Any?>) {
        val host = RoutingChannel.hostChannel
        if (!KuiklyPlatform.isOnKuiklyThread() && host != null) {
            ChannelNavigator(host).open(page, params)
            return
        }
        val data = JSONObject()
        params.forEach { (k, v) ->
            when (v) {
                null -> Unit
                is String, is Int, is Long, is Double, is Boolean -> data.put(k, v)
                else -> data.put(k, v.toString())
            }
        }
        router().openPage(page, data)
    }

    override fun back() {
        val host = RoutingChannel.hostChannel
        if (!KuiklyPlatform.isOnKuiklyThread() && host != null) ChannelNavigator(host).back() else router().closePage()
    }

    private fun router(): RouterModule = KuiklyPlatform.module(RouterModule.MODULE_NAME)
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
)
