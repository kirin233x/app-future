package com.carai.app.android.module

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.carai.app.android.host.HostRuntime
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONObject

/** Module 的 Context：Kuikly 页面里取页面的，经宿主通道调用（原生页面 / 启动阶段）时取 Application */
internal val KuiklyRenderBaseModule.appContext: Context get() = context ?: HostRuntime.app

/** Module 的 Activity：Kuikly 页面里取页面的，否则取当前前台 Activity */
internal val KuiklyRenderBaseModule.hostActivity: Activity? get() = activity ?: HostRuntime.currentActivity

/** 原生 Module 公共工具：回调统一切到主线程、以 JSON 字符串回传（与 iOS / 鸿蒙保持一致） */
internal object ModuleSupport {
    private val main = Handler(Looper.getMainLooper())

    fun reply(callback: ((Any?) -> Unit)?, data: JSONObject) {
        if (callback == null) return
        val text = data.toString()
        if (Looper.myLooper() == Looper.getMainLooper()) callback(text) else main.post { callback(text) }
    }

    fun ok(vararg pairs: Pair<String, Any?>) = JSONObject().apply {
        put("ok", true)
        pairs.forEach { (k, v) -> put(k, v) }
    }

    fun fail(code: String, message: String) = JSONObject().apply {
        put("ok", false)
        put("code", code)
        put("message", message)
    }

    fun args(params: String?) = if (params.isNullOrEmpty()) JSONObject() else JSONObject(params)
}
