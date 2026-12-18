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

/** 协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt） */
class KRTrackerModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        when (method) {
            "track" -> adapter.track(a.optString("name"), a.optString("type"), a.optJSONObject("params") ?: JSONObject(), a.optLong("time"))
            "setUserId" -> adapter.setUserId(a.optString("userId").ifEmpty { null })
            "setCommonParams" -> adapter.setCommonParams(a.optJSONObject("params") ?: JSONObject())
            "flush" -> adapter.flush()
            else -> return super.call(method, params, callback)
        }
        return null
    }

    companion object {
        const val MODULE_NAME = "KRTrackerModule"
        @Volatile var adapter: TrackerAdapter = LogTrackerAdapter
    }
}
