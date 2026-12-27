// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRPushModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object PushSamples {
    const val REGISTER_PARAMS = """{}"""
    const val REGISTER = """{"ok": true, "provider": "hms", "token": "t1"}"""
    const val SHOW_PARAMS = """{"id": "n1", "title": "充电完成", "body": "已充到 80%", "channel": "vehicle", "link": "carai://home", "progress": 62}"""
    const val CANCEL_PARAMS = """{"id": "n1"}"""
    const val CANCEL_ALL_PARAMS = """{}"""
    const val SET_BADGE_PARAMS = """{"count": 3}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRPushModule.register") { _, emit -> emit(REGISTER) }
}
