package com.carai.app.uikit.bridge

import com.carai.app.core.tracker.TrackEvent
import com.carai.app.core.tracker.TrackerProvider

/**
 * 埋点 Module（异步，只发不收）。三端 KRTrackerModule 把事件转给宿主里的 `TrackerAdapter`
 * （默认实现只打日志；接入灯塔 / 神策 / Firebase 等 SDK 时只改宿主的 Adapter，共享层不动）。
 *
 * | 方法 | 参数 |
 * |---|---|
 * | track | {name, type:"custom|click|exposure|page_view|page_leave", params:{}, time} |
 * | setUserId | {userId}（空串 = 登出） |
 * | setCommonParams | {params:{}} |
 * | flush | {} |
 */
class TrackerModule : BridgeModule() {
    override fun moduleName() = MODULE_NAME
    companion object { const val MODULE_NAME = "KRTrackerModule" }
}

class NativeTrackerProvider : TrackerProvider {
    override val name = "native"
    private val m: TrackerModule? get() = if (KuiklyPlatform.hasPager) KuiklyPlatform.module(TrackerModule.MODULE_NAME) else null

    override fun track(event: TrackEvent) {
        m?.post("track", jsonOf("name" to event.name, "type" to event.type.name.lowercase(), "params" to event.params, "time" to event.timeMillis))
    }
    override fun setUserId(userId: String?) { m?.post("setUserId", jsonOf("userId" to (userId ?: ""))) }
    override fun setCommonParams(params: Map<String, Any?>) { m?.post("setCommonParams", jsonOf("params" to params)) }
    override fun flush() { m?.post("flush") }
}
