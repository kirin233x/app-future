// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRSocketModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object SocketSamples {
    const val OPEN_PARAMS = """{"id": "s1", "url": "wss://example.com", "headers": {"A": "1"}}"""
    const val OPEN_OPENED = """{"event": "progress", "type": "open"}"""
    const val OPEN_TEXT = """{"event": "progress", "type": "text", "text": "hi"}"""
    const val OPEN_CLOSED = """{"event": "complete", "code": 4001, "reason": "auth"}"""
    const val OPEN_FAILED = """{"event": "error", "message": "HTTP 401"}"""
    const val SEND_PARAMS = """{"id": "s1", "text": "hi"}"""
    const val CLOSE_PARAMS = """{"id": "s1"}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRSocketModule.open") { _, emit -> emit(OPEN_OPENED); emit(OPEN_TEXT); emit(OPEN_CLOSED) }
}
