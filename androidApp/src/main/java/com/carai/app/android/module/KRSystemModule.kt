package com.carai.app.android.module

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import android.view.View
import com.carai.app.android.adapter.KRRouterAdapter
import com.carai.app.android.host.HostRuntime
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule

/** 系统能力 Module（异步、只发不收）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt） */
class KRSystemModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        when (method) {
            "setStatusBarStyle" -> hostActivity?.runOnUiThread { setStatusBar(a.optBoolean("darkContent", true)) }
            "openAppSettings" -> KRPermissionModule.openAppSettings(hostActivity ?: appContext)
            "copyToClipboard" -> {
                val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("text", a.optString("text")))
            }
            // 原生页面发起的路由（Kuikly 页面走 Kuikly 自带 RouterModule），落到同一个 KRRouterAdapter
            "openPage" -> HostRuntime.runOnMain {
                KRRouterAdapter.openPage(hostActivity ?: appContext, a.optString("page"), a.optJSONObject("params") ?: org.json.JSONObject())
            }
            "closePage" -> HostRuntime.runOnMain { hostActivity?.finish() }
            "log" -> {
                val tag = a.optString("tag")
                val msg = a.optString("message")
                when (a.optString("level")) {
                    "error" -> Log.e(tag, msg)
                    "warn" -> Log.w(tag, msg)
                    "info" -> Log.i(tag, msg)
                    else -> Log.d(tag, msg)
                }
            }
            else -> return super.call(method, params, callback)
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun setStatusBar(darkContent: Boolean) {
        val window = hostActivity?.window ?: return
        window.navigationBarColor = if (darkContent) 0xFFFFFFFF.toInt() else 0xFF1A1D23.toInt()
        val decor = window.decorView
        var flags = decor.systemUiVisibility or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        flags = if (darkContent) flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        decor.systemUiVisibility = flags
    }

    companion object { const val MODULE_NAME = "KRSystemModule" }
}
