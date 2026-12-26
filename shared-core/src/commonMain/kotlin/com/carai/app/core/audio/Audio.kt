package com.carai.app.core.audio

import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult

/** 录好的音频：缓存目录里的 AAC 文件（.m4a），上传完可以删 */
data class RecordedAudio(val path: String, val durationMs: Long, val size: Long, val mimeType: String = "audio/mp4")

/** 正在录音。[level] 是当前音量 0..1，用来画声波 */
data class Recording(val durationMs: Long = 0, val level: Float = 0f)

/** 正在播放（或暂停）的音频 */
data class Playback(val source: String, val positionMs: Long = 0, val durationMs: Long = 0, val paused: Boolean = false)

/** 原生录音状态。[db] 是分贝，0 最大、-160 是没有声音 */
data class RecordStatus(val durationMs: Long, val db: Float)

enum class PlayState(val id: String) {
    PLAYING("playing"), PAUSED("paused"), ENDED("ended");

    companion object {
        fun of(id: String): PlayState = entries.firstOrNull { it.id == id } ?: ENDED
    }
}

data class PlayStatus(val state: PlayState, val positionMs: Long, val durationMs: Long)

/** SPI：原生 KRAudioModule。同时只有一路录音、一路播放；页面和业务用 [AudioRecorder] / [AudioPlayer] */
interface AudioEngine {
    suspend fun startRecord(path: String): AppResult<Unit>
    /** 失败表示录音中断了（来电、被别的 App 占用） */
    suspend fun recordStatus(): AppResult<RecordStatus>
    suspend fun stopRecord(): AppResult<RecordedAudio>
    /** 停止并删掉文件 */
    fun cancelRecord()

    /** [source] 是本地路径或 http(s) 地址；开始出声后返回 */
    suspend fun startPlay(source: String): AppResult<Unit>
    suspend fun playStatus(): AppResult<PlayStatus>
    fun pausePlay()
    fun resumePlay()
    fun seekPlay(positionMs: Long)
    fun stopPlay()
}

/** 单测 / 预览：时间由 [recordedMs]、[playStatus] 控制 */
class FakeAudioEngine : AudioEngine {
    val calls = mutableListOf<String>()
    var recordedMs = 0L
    var db = -25f
    var interrupted = false
    var play = PlayStatus(PlayState.PLAYING, 0, 3_000)
    private var path = ""

    override suspend fun startRecord(path: String): AppResult<Unit> {
        this.path = path
        calls += "startRecord"
        return AppResult.Success(Unit)
    }

    override suspend fun recordStatus(): AppResult<RecordStatus> {
        if (interrupted) return AppResult.Failure(AppError.Platform("interrupted", "interrupted"))
        recordedMs += 100
        return AppResult.Success(RecordStatus(recordedMs, db))
    }

    override suspend fun stopRecord(): AppResult<RecordedAudio> {
        calls += "stopRecord"
        return AppResult.Success(RecordedAudio(path, recordedMs, recordedMs * 8))
    }

    override fun cancelRecord() { calls += "cancelRecord" }

    override suspend fun startPlay(source: String): AppResult<Unit> {
        calls += "startPlay $source"
        play = PlayStatus(PlayState.PLAYING, 0, play.durationMs)
        return AppResult.Success(Unit)
    }

    override suspend fun playStatus(): AppResult<PlayStatus> = AppResult.Success(play)
    override fun pausePlay() { play = play.copy(state = PlayState.PAUSED) }
    override fun resumePlay() { play = play.copy(state = PlayState.PLAYING) }
    override fun seekPlay(positionMs: Long) { play = play.copy(positionMs = positionMs) }
    override fun stopPlay() { calls += "stopPlay" }
}
