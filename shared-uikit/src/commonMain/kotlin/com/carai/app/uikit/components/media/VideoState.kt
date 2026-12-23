package com.carai.app.uikit.components.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

enum class VideoStatus { IDLE, LOADING, PLAYING, PAUSED, ENDED, FAILED }

/** 画面与播放区域比例不一致时：完整显示留黑边 / 裁剪铺满 / 拉伸 */
enum class VideoFit { CONTAIN, COVER, STRETCH }

/**
 * 播放器的状态与控制。放在列表外面持有，滑走再回来会从原来的位置继续：
 * ```
 * val video = rememberVideoState()
 * AppVideo(url, Modifier.fillMaxWidth().aspectRatio(16f / 9f), video, cover = coverUrl)
 * Text("${video.positionMs} / ${video.durationMs}")
 * ```
 */
@Stable
class VideoState(autoPlay: Boolean = false, muted: Boolean = false, startMs: Int = 0) {
    var status by mutableStateOf(if (autoPlay) VideoStatus.LOADING else VideoStatus.IDLE)
        internal set
    var positionMs by mutableStateOf(startMs)
        internal set
    /** 总时长，加载完成前为 0 */
    var durationMs by mutableStateOf(0)
        internal set
    var muted by mutableStateOf(muted)

    /** 用户想播放；实际是否在播还取决于是否在屏幕内、缓冲情况 */
    internal var wantPlay by mutableStateOf(autoPlay)
    /** 没点暂停却停了：来电或别的 App 抢走了声音。再点一次要能继续播 */
    internal val interrupted: Boolean get() = wantPlay && status == VideoStatus.PAUSED
    /** 第一次播放时才创建原生播放器，列表里的一堆视频不会同时占用解码器 */
    internal var created by mutableStateOf(autoPlay)
    internal var attempt by mutableStateOf(0)
    internal var seek by mutableStateOf("")
    private var seekSeq = 0

    fun play() {
        val replay = status == VideoStatus.ENDED
        if (status == VideoStatus.FAILED) { retry(); return }
        // wantPlay 本来就是 true 时属性没有变化，不会重新下发，借跳转让原生继续
        val resume = interrupted
        wantPlay = true
        if (!created) { created = true; status = VideoStatus.LOADING }
        if (replay) seekTo(0) else if (resume) seekTo(positionMs)
    }

    fun pause() { wantPlay = false }

    fun toggle() { if (wantPlay && !interrupted && status != VideoStatus.ENDED && status != VideoStatus.FAILED) pause() else play() }

    fun seekTo(ms: Int) {
        positionMs = ms.coerceAtLeast(0)
        // 三端的 VideoView 都没有 seek 方法，用自定义属性传；序号保证连续两次跳到同一位置也会生效
        if (created) seek = "$positionMs#${++seekSeq}#${if (wantPlay) 1 else 0}"
    }

    /** 失败后重新加载，从失败的位置继续 */
    fun retry() { attempt++; seek = ""; created = true; wantPlay = true; status = VideoStatus.LOADING }

    /** 原生播放器被回收后重新创建时，回到上次的位置 */
    internal fun onFirstFrame() { if (positionMs > 0) seekTo(positionMs) }
}

@Composable
fun rememberVideoState(autoPlay: Boolean = false, muted: Boolean = false, startMs: Int = 0): VideoState =
    remember { VideoState(autoPlay, muted, startMs) }

/** 毫秒 → 1:05 / 1:02:03 */
internal fun videoTime(ms: Int): String {
    val s = ms / 1000
    fun pad(n: Int) = n.toString().padStart(2, '0')
    return if (s >= 3600) "${s / 3600}:${pad(s / 60 % 60)}:${pad(s % 60)}" else "${s / 60}:${pad(s % 60)}"
}
