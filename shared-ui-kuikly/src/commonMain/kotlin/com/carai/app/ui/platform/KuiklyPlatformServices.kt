package com.carai.app.ui.platform

import com.carai.app.core.kv.KeyValueStoreFactory
import com.carai.app.core.log.LogLevel
import com.carai.app.core.log.LogSink
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformServices
import com.carai.app.core.platform.PlatformType
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.SystemClock
import com.tencent.kuikly.core.log.KLog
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
)

/** 生产环境的平台能力：网络 = Kuikly NetworkModule，KV = 原生 MMKV，日志 = KLog */
class KuiklyPlatformServices(
    override val deviceInfo: DeviceInfo,
    override val httpEngine: HttpEngine = KuiklyHttpEngine(),
    override val kvFactory: KeyValueStoreFactory = KuiklyKeyValueStoreFactory(),
    override val logSink: LogSink? = KuiklyLogSink,
    override val clock: AppClock = SystemClock,
) : PlatformServices
