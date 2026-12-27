// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRAudioModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object AudioSamples {
    const val RECORD_START_PARAMS = """{"path": "/data/a.m4a"}"""
    const val RECORD_START = """{"ok": true}"""
    const val RECORD_STATUS_PARAMS = """{}"""
    const val RECORD_STATUS = """{"ok": true, "ms": 1200, "db": -12.5}"""
    const val RECORD_STOP_PARAMS = """{}"""
    const val RECORD_STOP = """{"ok": true, "ms": 1300, "size": 9000}"""
    const val RECORD_CANCEL_PARAMS = """{}"""
    const val PLAY_START_PARAMS = """{"source": "/data/a.m4a"}"""
    const val PLAY_START = """{"ok": true}"""
    const val PLAY_STATUS_PARAMS = """{}"""
    const val PLAY_STATUS = """{"ok": true, "state": "paused", "ms": 10, "durationMs": 1300}"""
    const val PLAY_PAUSE_PARAMS = """{}"""
    const val PLAY_RESUME_PARAMS = """{}"""
    const val PLAY_SEEK_PARAMS = """{"ms": 500}"""
    const val PLAY_STOP_PARAMS = """{}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRAudioModule.recordStart") { _, emit -> emit(RECORD_START) }
        .onAsync("KRAudioModule.recordStatus") { _, emit -> emit(RECORD_STATUS) }
        .onAsync("KRAudioModule.recordStop") { _, emit -> emit(RECORD_STOP) }
        .onAsync("KRAudioModule.playStart") { _, emit -> emit(PLAY_START) }
        .onAsync("KRAudioModule.playStatus") { _, emit -> emit(PLAY_STATUS) }
}
