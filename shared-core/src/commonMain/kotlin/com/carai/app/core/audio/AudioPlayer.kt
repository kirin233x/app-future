package com.carai.app.core.audio

import com.carai.app.core.result.AppResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/** 播放音频，全 App 同时只有一路：播新的会停掉旧的。用 `graph.core.player`；视频用组件 `AppVideo` */
class AudioPlayer(private val engine: AudioEngine) {
    private val _state = MutableStateFlow<Playback?>(null)

    /** null 表示没有在播。列表里用 `state?.source == 这一条的地址` 判断是不是自己 */
    val state: StateFlow<Playback?> = _state.asStateFlow()

    private var stopSignal: CompletableDeferred<Unit>? = null

    /**
     * 播放 [source]（本地路径或 http(s) 地址），播完、被 [stop] 或被另一次播放顶掉时返回。
     * 调用它的协程被取消（离开页面）时自动停止。
     */
    suspend fun play(source: String): AppResult<Unit> {
        stop()
        val signal = CompletableDeferred<Unit>()
        stopSignal = signal
        _state.value = Playback(source)
        try {
            val started = engine.startPlay(source)
            if (started is AppResult.Failure) return started
            while (!signal.isCompleted) {
                val status = when (val r = engine.playStatus()) {
                    is AppResult.Success -> r.value
                    is AppResult.Failure -> return r
                }
                if (signal.isCompleted || status.state == PlayState.ENDED) break
                _state.value = Playback(source, status.positionMs, status.durationMs, status.state == PlayState.PAUSED)
                withTimeoutOrNull(POLL_MS) { signal.await() }
            }
            return AppResult.Success(Unit)
        } finally {
            // 已经被另一次播放顶掉时，原生播放器是别人的，不能停
            if (stopSignal === signal) stop()
        }
    }

    fun pause() {
        val now = _state.value ?: return
        engine.pausePlay()
        _state.value = now.copy(paused = true)
    }

    fun resume() {
        val now = _state.value ?: return
        engine.resumePlay()
        _state.value = now.copy(paused = false)
    }

    fun seekTo(positionMs: Long) {
        val now = _state.value ?: return
        engine.seekPlay(positionMs)
        _state.value = now.copy(positionMs = positionMs)
    }

    fun stop() {
        val signal = stopSignal ?: return
        stopSignal = null
        _state.value = null
        engine.stopPlay()
        signal.complete(Unit)
    }

    private companion object {
        const val POLL_MS = 200L
    }
}
