package com.carai.app.uikit.components.media

import com.tencent.kuikly.core.base.Attr
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.event.Event
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/** 三端原生 Lottie 视图 `KRLottieView` 的共享声明，协议见 docs/modules/native-view.md。页面里用 [AppLottie] */
internal class LottieNativeView : DeclarativeBaseView<LottieNativeAttr, LottieNativeEvent>() {
    override fun createAttr() = LottieNativeAttr()
    override fun createEvent() = LottieNativeEvent()
    override fun viewName() = "KRLottieView"
}

internal class LottieNativeAttr : Attr() {
    fun source(path: String) { "source" with path }
    fun loop(on: Boolean) { "loop" with if (on) 1 else 0 }
    fun speed(value: Float) { "speed" with value }
    /** 0..1 停在这一帧；负数表示不指定 */
    fun progress(value: Float) { "progress" with value }
    fun playing(on: Boolean) { "playing" with if (on) 1 else 0 }
}

internal class LottieNativeEvent : Event() {
    /** 事件名：onFinish / onError */
    fun on(name: String, handler: (JSONObject) -> Unit) = register(name) { handler(it as? JSONObject ?: JSONObject()) }
}
