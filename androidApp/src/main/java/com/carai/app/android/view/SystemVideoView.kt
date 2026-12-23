package com.carai.app.android.view

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import com.tencent.kuikly.core.render.android.adapter.IKRVideoView
import com.tencent.kuikly.core.render.android.adapter.IKRVideoViewAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRVideoViewListener
import com.tencent.kuikly.core.render.android.expand.component.KRVideoPlayState
import com.tencent.kuikly.core.render.android.expand.component.KRVideoViewContentMode

/**
 * 共享层 AppVideo 的 Android 落地：系统 MediaPlayer + TextureView，不增加包体。
 * 需要自适应码率 / 缓存 / DRM 时换成 media3 ExoPlayer，只改这个文件即可。
 */
object KRVideoAdapter : IKRVideoViewAdapter {
    override fun createVideoView(context: Context, src: String, listener: IKRVideoViewListener): IKRVideoView =
        SystemVideoView(context, src, listener)
}

private class SystemVideoView(context: Context, private val src: String, private val listener: IKRVideoViewListener) :
    FrameLayout(context), IKRVideoView, TextureView.SurfaceTextureListener {

    private val texture = TextureView(context)
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var ended = false
    private var wantPlay = false
    private var muted = false
    private var rate = 1f
    private var pendingSeek = -1L
    private var firstFrame = false
    private var mode = KRVideoViewContentMode.KRVideoViewContentModeScaleAspectFit

    init {
        texture.surfaceTextureListener = this
        addView(texture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private val ticker = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (prepared && !ended) listener.playTimeDidChangedWithCurrentTime(p.currentPosition.toLong(), p.duration.coerceAtLeast(0).toLong())
            main.postDelayed(this, 250)
        }
    }

    // 其他 App 开始播放（或来电）时让出声音
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change < 0 && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) main.post { pause() }
    }

    private fun ensurePlayer() {
        if (player != null) return
        val p = MediaPlayer()
        player = p
        p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
        p.setOnPreparedListener {
            prepared = true
            applyVolume()
            applyContentMode()
            listener.playTimeDidChangedWithCurrentTime(0, p.duration.coerceAtLeast(0).toLong())
            if (pendingSeek >= 0) { p.seekTo(pendingSeek.toInt()); pendingSeek = -1 }
            if (wantPlay) startPlaying() else notifyState(KRVideoPlayState.KRVideoPlayStatePaused)
            main.removeCallbacks(ticker)
            main.post(ticker)
        }
        p.setOnVideoSizeChangedListener { _, _, _ -> applyContentMode() }
        p.setOnInfoListener { _, what, _ ->
            when (what) {
                MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> onFirstFrame()
                MediaPlayer.MEDIA_INFO_BUFFERING_START -> notifyState(KRVideoPlayState.KRVideoPlayStateCaching)
                MediaPlayer.MEDIA_INFO_BUFFERING_END -> notifyState(if (p.isPlaying) KRVideoPlayState.KRVideoPlayStatePlaying else KRVideoPlayState.KRVideoPlayStatePaused)
            }
            false
        }
        p.setOnCompletionListener {
            ended = true
            listener.playTimeDidChangedWithCurrentTime(p.duration.toLong(), p.duration.toLong())
            notifyState(KRVideoPlayState.KRVideoPlayStatePlayEnd)
        }
        p.setOnErrorListener { _, what, extra ->
            fail("$what/$extra")
            true
        }
        surface?.let(p::setSurface)
        try {
            if (src.startsWith("http")) p.setDataSource(src) else p.setDataSource(context, Uri.parse(src))
            p.prepareAsync()
        } catch (e: Exception) {
            // 地址非法时在创建阶段就抛异常；延后一拍，等共享层注册完回调
            main.post { fail(e.message.orEmpty()) }
        }
    }

    private fun fail(reason: String) {
        release()
        listener.videoPlayStateDidChangedWithState(KRVideoPlayState.KRVideoPlayStateFaild, mapOf("message" to reason))
    }

    private fun onFirstFrame() {
        if (!firstFrame) { firstFrame = true; listener.videoFirstFrameDidDisplay() }
    }

    private fun notifyState(state: KRVideoPlayState) = listener.videoPlayStateDidChangedWithState(state, emptyMap())

    private fun startPlaying() {
        val p = player ?: return
        ended = false
        if (!muted) takeAudioFocus()
        p.start()
        applyRate()
        notifyState(KRVideoPlayState.KRVideoPlayStatePlaying)
    }

    override fun preplay() = ensurePlayer()

    override fun play() {
        wantPlay = true
        ensurePlayer()
        if (prepared) startPlaying()
    }

    override fun pause() {
        wantPlay = false
        val p = player
        if (p == null) { ensurePlayer(); return }
        if (prepared && p.isPlaying) { p.pause(); notifyState(KRVideoPlayState.KRVideoPlayStatePaused) }
    }

    override fun stop() = release()

    @Suppress("DEPRECATION")
    private fun release() {
        main.removeCallbacks(ticker)
        audio.abandonAudioFocus(focusListener)
        prepared = false
        player?.release()
        player = null
    }

    override fun setMuted(muted: Boolean) {
        this.muted = muted
        applyVolume()
        if (!muted && player?.takeIf { prepared }?.isPlaying == true) takeAudioFocus()
    }

    @Suppress("DEPRECATION")
    private fun takeAudioFocus() {
        audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
    }

    private fun applyVolume() { val v = if (muted) 0f else 1f; player?.setVolume(v, v) }

    override fun setRate(rate: Float) { this.rate = rate; applyRate() }

    // 暂停时设置倍速会让 MediaPlayer 自动开始播放，所以只在播放中设置
    private fun applyRate() {
        val p = player ?: return
        if (prepared && p.isPlaying && p.playbackParams.speed != rate) p.playbackParams = p.playbackParams.setSpeed(rate)
    }

    override fun seekToTime(seekToTimeMs: Long) {
        val p = player
        if (p == null || !prepared) { pendingSeek = seekToTimeMs; return }
        p.seekTo(seekToTimeMs.toInt())
    }

    /** `seekTo` = 毫秒#序号#跳转后是否播放，见 docs/modules/native-view.md */
    override fun setProp(propKey: String, propValue: Any): Boolean {
        if (propKey != "seekTo") return false
        val parts = propValue.toString().split('#')
        seekToTime(parts[0].toLongOrNull() ?: return true)
        if (parts.getOrNull(2) == "1") { wantPlay = true; if (prepared && player?.isPlaying == false) startPlaying() }
        return true
    }

    override fun call(method: String, params: String?) = Unit

    override fun setVideoContentMode(videoViewContentMode: KRVideoViewContentMode) { mode = videoViewContentMode; applyContentMode() }

    /** TextureView 默认拉伸铺满，用矩阵还原比例 */
    private fun applyContentMode() {
        val vw = player?.takeIf { prepared }?.videoWidth?.toFloat() ?: return
        val vh = player?.videoHeight?.toFloat() ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (vw <= 0 || vh <= 0 || w <= 0 || h <= 0) return
        val scale = when (mode) {
            KRVideoViewContentMode.KRVideoViewContentModeScaleAspectFit -> minOf(w / vw, h / vh)
            KRVideoViewContentMode.KRVideoViewContentModeScaleAspectFill -> maxOf(w / vw, h / vh)
            KRVideoViewContentMode.KRVideoViewContentModeScaleToFill -> 0f
        }
        texture.setTransform(Matrix().apply { if (scale > 0) setScale(vw * scale / w, vh * scale / h, w / 2, h / 2) })
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyContentMode()
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        surface = Surface(st)
        player?.setSurface(surface)
        applyContentMode()
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = applyContentMode()

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        player?.setSurface(null)
        surface?.release()
        surface = null
        return true
    }

    // 部分机型不发 MEDIA_INFO_VIDEO_RENDERING_START，画面真正更新时补一次
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) { if (prepared) onFirstFrame() }
}
