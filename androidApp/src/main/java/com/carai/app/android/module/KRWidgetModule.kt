package com.carai.app.android.module

import com.carai.app.android.widget.HomeWidgets
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule

/** 桌面小组件 Module（只发不收）。协议见 docs/modules/bridge.md，显示见 widget/HomeWidgets.kt */
class KRWidgetModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        if (method != "update") return super.call(method, params, callback)
        val content = ModuleSupport.args(params)
        HomeWidgets.update(appContext, content.optString("id"), content)
        return null
    }

    companion object { const val MODULE_NAME = "KRWidgetModule" }
}
