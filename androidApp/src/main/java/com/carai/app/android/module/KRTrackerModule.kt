package com.carai.app.android.module

import android.util.Log
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONObject

/**
 * 埋点上报的原生出口。接入统计 SDK（灯塔 / 神策 / Firebase …）时实现 [TrackerAdapter]，
 * 在 MainApplication 里 `KRTrackerModule.adapter = XxxTrackerAdapter()`，共享层无需改动。
 */
interface TrackerAdapter {
    fun track(name: String, type: String, params: JSONObject, timeMillis: Long)
    fun setUserId(userId: String?) {}
    fun setCommonParams(params: JSONObject) {}
    fun flush() {}
}

/** 默认实现：只打 Logcat */
object LogTrackerAdapter : TrackerAdapter {
    override fun track(name: String, type: String, params: JSONObject, timeMillis: Long) {
        Log.d("Tracker", "[$type] $name $params")
    }
    override fun setUserId(userId: String?) { Log.d("Tracker", "userId=$userId") }
    override fun setCommonParams(params: JSONObject) { Log.d("Tracker", "common=$params") }
}

/**
 * 崩溃 SDK 出口。Bugly / Sentry 自己会抓原生崩溃；共享层捕获的问题（协程、Kuikly 页面、手动上报）经这里转给它：
 * `KRTrackerModule.crashAdapter = XxxCrashAdapter()`，例如 `CrashReport.postCatchedException(...)`。
 * 用户同意隐私协议之后才会调用；内容已脱敏，userId 是哈希。
 */
interface CrashAdapter {
    fun report(kind: String, type: String, message: String, stack: String, context: JSONObject)
    fun setUserId(hashedUserId: String?) {}
}

/** 协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt） */
class KRTrackerModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        when (method) {
            "track" -> adapter.track(a.optString("name"), a.optString("type"), a.optJSONObject("params") ?: JSONObject(), a.optLong("time"))
            "setUserId" -> adapter.setUserId(a.optString("userId").ifEmpty { null })
            "setCommonParams" -> adapter.setCommonParams(a.optJSONObject("params") ?: JSONObject())
            "flush" -> adapter.flush()
            "crash" -> crashAdapter?.report(
                a.optString("kind"), a.optString("type"), a.optString("message"), a.optString("stack"), a.optJSONObject("context") ?: JSONObject(),
            )
            "setCrashUserId" -> crashAdapter?.setUserId(a.optString("userId").ifEmpty { null })
            else -> return super.call(method, params, callback)
        }
        return null
    }

    companion object {
        const val MODULE_NAME = "KRTrackerModule"
        @Volatile var adapter: TrackerAdapter = LogTrackerAdapter
        @Volatile var crashAdapter: CrashAdapter? = null
    }
}
