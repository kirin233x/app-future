package com.carai.app.core.bridge

import com.carai.app.core.audio.AudioEngine
import com.carai.app.core.audio.PlayState
import com.carai.app.core.audio.PlayStatus
import com.carai.app.core.audio.RecordStatus
import com.carai.app.core.audio.RecordedAudio
import com.carai.app.core.bridge.protocol.AudioProtocol
import com.carai.app.core.result.AppResult

/** 录音和播放（KRAudioModule，异步单次）。进度靠定时查询，不用多次回调。协议见 docs/modules/bridge.md */
class NativeAudioEngine(private val channel: NativeChannel) : AudioEngine {
    private var recordPath = ""

    override suspend fun startRecord(path: String): AppResult<Unit> {
        recordPath = path
        return ask { AudioProtocol.recordStart(channel, path) }
    }

    override suspend fun recordStatus(): AppResult<RecordStatus> = ask { AudioProtocol.recordStatus(channel).let { RecordStatus(it.ms, it.db.toFloat()) } }
    override suspend fun stopRecord(): AppResult<RecordedAudio> = ask { AudioProtocol.recordStop(channel).let { RecordedAudio(recordPath, it.ms, it.size) } }
    override fun cancelRecord() = AudioProtocol.recordCancel(channel)

    /** 网络音频要先缓冲，等得久一点 */
    override suspend fun startPlay(source: String): AppResult<Unit> = nativeResult(20_000) { AudioProtocol.playStart(channel, source) }
    override suspend fun playStatus(): AppResult<PlayStatus> = ask { AudioProtocol.playStatus(channel).let { PlayStatus(PlayState.of(it.state), it.ms, it.durationMs) } }
    override fun pausePlay() = AudioProtocol.playPause(channel)
    override fun resumePlay() = AudioProtocol.playResume(channel)
    override fun seekPlay(positionMs: Long) = AudioProtocol.playSeek(channel, positionMs)
    override fun stopPlay() = AudioProtocol.playStop(channel)

    private suspend fun <T : Any> ask(call: suspend () -> T) = nativeResult(5_000, call)
}
