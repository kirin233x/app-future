// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRTrackerModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object TrackerSamples {
    const val TRACK_PARAMS = """{"name": "open_post", "type": "click", "params": {"id": "p1"}, "time": 1798340400000}"""
    const val SET_USER_ID_PARAMS = """{"userId": "u1"}"""
    const val SET_COMMON_PARAMS_PARAMS = """{"params": {"channel": "official"}}"""
    const val FLUSH_PARAMS = """{}"""
    const val CRASH_PARAMS = """{"kind": "non_fatal", "type": "IllegalStateException", "message": "bad", "stack": "at a", "context": {"page": "home"}, "time": 1798340400000}"""
    const val SET_CRASH_USER_ID_PARAMS = """{"userId": "u1"}"""

    fun channel() = FakeNativeChannel()
}
