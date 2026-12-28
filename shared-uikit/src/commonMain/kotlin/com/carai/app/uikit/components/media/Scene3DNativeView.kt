package com.carai.app.uikit.components.media

import com.tencent.kuikly.core.base.Attr
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.event.Event
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/** 三端原生 3D 视图 `KRScene3DView` 的共享声明，协议见 docs/modules/scene3d.md。页面里用 [Scene3D] */
internal class Scene3DNativeView : DeclarativeBaseView<Scene3DNativeAttr, Scene3DNativeEvent>() {
    override fun createAttr() = Scene3DNativeAttr()
    override fun createEvent() = Scene3DNativeEvent()
    override fun viewName() = "KRScene3DView"

    fun pick(x: Float, y: Float, callback: (JSONObject?) -> Unit) = performTaskWhenRenderViewDidLoad {
        renderView?.callMethod("pick", "$x,$y") { callback(it) }
    }
}

internal class Scene3DNativeAttr : Attr() {
    /** 属性名：model / scene / camera / rotations / texture / anchors，值除 model 外都是 JSON */
    fun set(name: String, value: String) { name with value }
    fun animate(on: Boolean) { "animate" with if (on) 1 else 0 }
}

internal class Scene3DNativeEvent : Event() {
    /** 事件名：onReady / onError / onTap / onAnchors */
    fun on(name: String, handler: (JSONObject) -> Unit) = register(name) { handler(it as? JSONObject ?: JSONObject()) }
}
