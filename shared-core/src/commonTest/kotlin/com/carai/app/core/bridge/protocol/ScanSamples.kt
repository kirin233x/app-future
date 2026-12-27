// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRScanModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object ScanSamples {
    const val SCAN_PARAMS = """{}"""
    const val SCAN = """{"ok": true, "text": "https://example.com"}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRScanModule.scan") { _, emit -> emit(SCAN) }
}
