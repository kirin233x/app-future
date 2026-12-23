package com.carai.app.uikit.components.media

import com.tencent.kuikly.core.base.Attr
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.event.Event
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/** 三端原生网页视图 `KRAppWebView` 的共享声明，协议见 docs/modules/native-view.md。页面里用 [AppWebView] */
internal class WebNativeView : DeclarativeBaseView<WebNativeAttr, WebNativeEvent>() {
    override fun createAttr() = WebNativeAttr()
    override fun createEvent() = WebNativeEvent()
    override fun viewName() = "KRAppWebView"

    fun call(method: String, params: String = "", callback: ((JSONObject?) -> Unit)? = null) = performTaskWhenRenderViewDidLoad {
        renderView?.callMethod(method, params) { callback?.invoke(it) }
    }
}

internal class WebNativeAttr : Attr() {
    /** 规则要先于地址设置，原生端按它判断能否就地打开 */
    fun rules(hosts: String, allowHttp: Boolean) {
        "allowedHosts" with hosts
        "allowHttp" with if (allowHttp) 1 else 0
    }
    fun url(url: String) { "url" with url }
    fun html(html: String) { "html" with html }
}

internal class WebNativeEvent : Event() {
    /** 事件名：onProgress / onState / onError / onMessage / onOpenUrl */
    fun on(name: String, handler: (JSONObject) -> Unit) = register(name) { handler(it as? JSONObject ?: JSONObject()) }
}
