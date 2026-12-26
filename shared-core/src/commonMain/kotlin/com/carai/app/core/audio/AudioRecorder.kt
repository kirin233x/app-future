package com.carai.app.core.audio

import com.carai.app.core.i18n.i18n
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.CacheDirs
import com.carai.app.core.storage.FileSystem
import com.carai.app.core.storage.Paths
import com.carai.app.core.util.Ids
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/** 录音，全 App 同时只有一路。用 `graph.core.recorder` */
class AudioRecorder(
    private val engine: AudioEngine,
    private val player: AudioPlayer,
    private val permissions: PermissionManager,
    private val files: FileSystem,
) {
    private val _state = MutableStateFlow<Recording?>(null)

    /** null 表示没有在录 */
    val state: StateFlow<Recording?> = _state.asStateFlow()

    private var stopSignal: CompletableDeferred<Unit>? = null

    /**
     * 开始录音，直到调用 [stop] 或录满 [maxMs] 才返回文件。
     * 调用它的协程被取消（离开页面、用户上滑取消）时，录到一半的文件自动删除。
     */
    suspend fun record(maxMs: Long = 60_000): AppResult<RecordedAudio> {
        if (stopSignal != null) return AppResult.Failure(AppError.Platform("busy", i18n("core_recording_busy")))
        val signal = CompletableDeferred<Unit>()
        stopSignal = signal
        try {
            val granted = permissions.require(Permission.MICROPHONE)
            if (granted is AppResult.Failure) return granted
            // 申请权限时用户已经松手了
            if (signal.isCompleted) return AppResult.Failure(AppError.Cancelled())
            player.stop()
            return capture(maxMs, signal)
        } finally {
            stopSignal = null
            _state.value = null
        }
    }

    private suspend fun capture(maxMs: Long, signal: CompletableDeferred<Unit>): AppResult<RecordedAudio> {
        var finished = false
        try {
            val started = engine.startRecord(Paths.join(files.cacheDir, CacheDirs.AUDIO, "${Ids.uuid()}.m4a"))
            if (started is AppResult.Failure) return started
            _state.value = Recording()
            while (true) {
                if (withTimeoutOrNull(POLL_MS) { signal.await() } != null) break
                val status = when (val r = engine.recordStatus()) {
                    is AppResult.Success -> r.value
                    is AppResult.Failure -> return r
                }
                _state.value = Recording(status.durationMs, ((status.db - SILENCE_DB) / -SILENCE_DB).coerceIn(0f, 1f))
                if (status.durationMs >= maxMs) break
            }
            return engine.stopRecord().also { finished = it is AppResult.Success }
        } finally {
            if (!finished) engine.cancelRecord()
        }
    }

    /** 录完了，[record] 返回文件 */
    fun stop() {
        stopSignal?.complete(Unit)
    }

    private companion object {
        const val POLL_MS = 100L
        /** 低于这个分贝当作没有声音 */
        const val SILENCE_DB = -50f
    }
}
