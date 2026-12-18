package com.carai.app.android.module

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.View
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule

/** 系统能力 Module（异步、只发不收）。协议见 shared-uikit/.../bridge/SystemBridge.kt */
class KRSystemModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        when (method) {
            "setStatusBarStyle" -> activity?.runOnUiThread { setStatusBar(a.optBoolean("darkContent", true)) }
            "openAppSettings" -> KRPermissionModule.openAppSettings(activity ?: context!!)
            "copyToClipboard" -> {
                val cm = context?.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("text", a.optString("text")))
            }
            else -> return super.call(method, params, callback)
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun setStatusBar(darkContent: Boolean) {
        val window = activity?.window ?: return
        window.navigationBarColor = if (darkContent) 0xFFFFFFFF.toInt() else 0xFF1A1D23.toInt()
        val decor = window.decorView
        var flags = decor.systemUiVisibility or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        flags = if (darkContent) flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        decor.systemUiVisibility = flags
    }

    companion object { const val MODULE_NAME = "KRSystemModule" }
}
