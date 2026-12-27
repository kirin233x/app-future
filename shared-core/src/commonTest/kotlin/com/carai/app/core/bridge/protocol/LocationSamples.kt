// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRLocationModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object LocationSamples {
    const val CURRENT_PARAMS = """{"accuracy": "balanced", "timeoutMs": 10000, "maxCacheAgeMs": 60000}"""
    const val CURRENT = """{"ok": true, "latitude": 31.2304, "longitude": 121.4737, "accuracy": 20.5, "altitude": 4.2, "speed": 1.5, "time": 1798340400000}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRLocationModule.current") { _, emit -> emit(CURRENT) }
}
