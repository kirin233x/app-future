// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRAudioModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs

internal object AudioProtocol {
    const val MODULE = "KRAudioModule"
    const val VERSION = 1

    suspend fun recordStart(native: NativeChannel, path: String): Unit {
        val r = native.await(MODULE, "recordStart", nativeArgs("path" to path))
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    object RecordStartErrors {
        const val FAILED = "failed"  // 无法录音或播放
        const val UNSUPPORTED = "unsupported"  // 这一端没有这个方法
    }

    suspend fun recordStatus(native: NativeChannel): RecordStatus {
        val r = native.await(MODULE, "recordStatus", "{}")
        if (!r.ok) throw NativeException(r.code, r.message)
        return RecordStatus(r)
    }

    class RecordStatus(r: NativeResult) {
        val ms: Long = r.longField("ms")  // 已录时长或播放位置，毫秒
        val db: Double = r.doubleField("db", -160.0)  // 上次查询以来的最大音量，分贝，0 最大
    }

    object RecordStatusErrors {
        const val INTERRUPTED = "interrupted"  // 录音被打断
    }

    suspend fun recordStop(native: NativeChannel): RecordStop {
        val r = native.await(MODULE, "recordStop", "{}")
        if (!r.ok) throw NativeException(r.code, r.message)
        return RecordStop(r)
    }

    class RecordStop(r: NativeResult) {
        val ms: Long = r.longField("ms")
        val size: Long = r.longField("size")  // 字节
    }

    object RecordStopErrors {
        const val IDLE = "idle"  // 没有在录音
        const val TOO_SHORT = "too_short"  // 录音太短，没有文件
    }

    /** 停止并删掉文件 */
    fun recordCancel(native: NativeChannel) =
        native.post(MODULE, "recordCancel", "{}")

    /** 出声后才回调；先停掉正在播的 */
    suspend fun playStart(native: NativeChannel, source: String): Unit {
        val r = native.await(MODULE, "playStart", nativeArgs("source" to source))
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    object PlayStartErrors {
        const val FAILED = "failed"  // 无法播放
    }

    suspend fun playStatus(native: NativeChannel): PlayStatus {
        val r = native.await(MODULE, "playStatus", "{}")
        if (!r.ok) throw NativeException(r.code, r.message)
        return PlayStatus(r)
    }

    class PlayStatus(r: NativeResult) {
        val state: String = r.stringField("state")
        val ms: Long = r.longField("ms")
        val durationMs: Long = r.longField("durationMs")
    }

    object PlayStatusErrors {
        const val IDLE = "idle"  // 没有在播放
    }

    fun playPause(native: NativeChannel) =
        native.post(MODULE, "playPause", "{}")

    fun playResume(native: NativeChannel) =
        native.post(MODULE, "playResume", "{}")

    fun playSeek(native: NativeChannel, ms: Long) =
        native.post(MODULE, "playSeek", nativeArgs("ms" to ms))

    fun playStop(native: NativeChannel) =
        native.post(MODULE, "playStop", "{}")
}
