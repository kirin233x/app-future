package com.carai.app.core.bridge

import com.carai.app.core.audio.AudioEngine
import com.carai.app.core.audio.PlayState
import com.carai.app.core.audio.PlayStatus
import com.carai.app.core.audio.RecordStatus
import com.carai.app.core.audio.RecordedAudio
import com.carai.app.core.bridge.NativeModuleNames as M
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map

/** 录音和播放（KRAudioModule，异步单次）。进度靠定时查询，不用多次回调。协议见 docs/modules/bridge.md */
class NativeAudioEngine(private val channel: NativeChannel) : AudioEngine {
    private var recordPath = ""

    override suspend fun startRecord(path: String): AppResult<Unit> {
        recordPath = path
        return ask("recordStart", "path" to path).map { }
    }

    override suspend fun recordStatus(): AppResult<RecordStatus> =
        ask("recordStatus").map { RecordStatus(it.long("ms"), it.double("db", -160.0).toFloat()) }

    override suspend fun stopRecord(): AppResult<RecordedAudio> =
        ask("recordStop").map { RecordedAudio(recordPath, it.long("ms"), it.long("size")) }

    override fun cancelRecord() = channel.post(M.AUDIO, "recordCancel")

    /** 网络音频要先缓冲，等得久一点 */
    override suspend fun startPlay(source: String): AppResult<Unit> =
        channel.request(M.AUDIO, "playStart", 20_000, "source" to source).map { }

    override suspend fun playStatus(): AppResult<PlayStatus> =
        ask("playStatus").map { PlayStatus(PlayState.of(it.str("state")), it.long("ms"), it.long("durationMs")) }

    override fun pausePlay() = channel.post(M.AUDIO, "playPause")
    override fun resumePlay() = channel.post(M.AUDIO, "playResume")
    override fun seekPlay(positionMs: Long) = channel.post(M.AUDIO, "playSeek", nativeArgs("ms" to positionMs))
    override fun stopPlay() = channel.post(M.AUDIO, "playStop")

    private suspend fun ask(method: String, vararg args: Pair<String, Any?>) = channel.request(M.AUDIO, method, 5_000, *args)
}
