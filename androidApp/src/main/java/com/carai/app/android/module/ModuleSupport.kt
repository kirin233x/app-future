package com.carai.app.android.module

import android.os.Handler
import android.os.Looper
import org.json.JSONObject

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
