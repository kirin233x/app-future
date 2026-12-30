package com.carai.app.android.preview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.View
import com.tencent.kuikly.core.render.android.adapter.HRImageLoadOption
import com.tencent.kuikly.core.render.android.adapter.IKRImageAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRVideoView
import com.tencent.kuikly.core.render.android.adapter.IKRVideoViewAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRVideoViewListener
import com.tencent.kuikly.core.render.android.expand.component.KRVideoPlayState
import com.tencent.kuikly.core.render.android.expand.component.KRVideoViewContentMode
import java.io.IOException
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 预览不联网：按 URL 生成稳定的渐变色块代替图片；文件名以 fail / loading 开头的分别模拟加载失败、一直加载中 */
internal object PlaceholderImages : IKRImageAdapter {
    override fun fetchDrawable(imageLoadOption: HRImageLoadOption, callback: (drawable: Drawable?) -> Unit) {
        val name = imageLoadOption.src.substringAfterLast('/')
        // 安装包里的图片显示真的
        if (imageLoadOption.isAssets()) {
            val path = imageLoadOption.src.removePrefix(HRImageLoadOption.SCHEME_ASSETS)
            val bitmap = try { RuntimeEnvironment.getApplication().assets.open(path).use(BitmapFactory::decodeStream) } catch (e: IOException) { null }
            callback(bitmap?.let { BitmapDrawable(null, it) })
            return
        }
        if (name.startsWith("loading")) return
        if (name.startsWith("fail")) { callback(null); return }
        val hue = (imageLoadOption.src.hashCode() and 0xffff) % 360f
        val b = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        val colors = intArrayOf(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.35f, 0.85f)), android.graphics.Color.HSVToColor(floatArrayOf((hue + 40) % 360, 0.55f, 0.6f)))
        Canvas(b).drawRect(0f, 0f, 300f, 200f, Paint().apply { shader = LinearGradient(0f, 0f, 300f, 200f, colors, null, Shader.TileMode.CLAMP) })
        callback(BitmapDrawable(null, b))
    }
}

/** 预览里没有解码器：用色块模拟一段 10 秒的视频，按真实协议回调状态与进度；地址含 invalid 时模拟失败 */
internal object PlaceholderVideos : IKRVideoViewAdapter {
    override fun createVideoView(context: Context, src: String, listener: IKRVideoViewListener): IKRVideoView = FakeVideo(context, src, listener)

    private class FakeVideo(context: Context, private val src: String, private val listener: IKRVideoViewListener) : View(context), IKRVideoView {
        private var position = 0L
        private var playing = false
        private val tick = object : Runnable {
            override fun run() {
                if (!playing) return
                position = (position + 250).coerceAtMost(TOTAL)
                listener.playTimeDidChangedWithCurrentTime(position, TOTAL)
                if (position >= TOTAL) { playing = false; listener.videoPlayStateDidChangedWithState(KRVideoPlayState.KRVideoPlayStatePlayEnd, emptyMap()) } else postDelayed(this, 250)
            }
        }

        init { setBackgroundColor(0xFF3A5A78.toInt()) }

        override fun preplay() = Unit
        override fun play() {
            post {
                if ("invalid" in src) { listener.videoPlayStateDidChangedWithState(KRVideoPlayState.KRVideoPlayStateFaild, emptyMap()); return@post }
                playing = true
                listener.videoFirstFrameDidDisplay()
                listener.videoPlayStateDidChangedWithState(KRVideoPlayState.KRVideoPlayStatePlaying, emptyMap())
                removeCallbacks(tick)
                post(tick)
            }
        }
        override fun pause() { if (playing) { playing = false; listener.videoPlayStateDidChangedWithState(KRVideoPlayState.KRVideoPlayStatePaused, emptyMap()) } }
        override fun stop() { playing = false }
        override fun setVideoContentMode(videoViewContentMode: KRVideoViewContentMode) = Unit
        override fun setMuted(muted: Boolean) = Unit
        override fun setRate(rate: Float) = Unit
        override fun seekToTime(seekToTimeMs: Long) { position = seekToTimeMs; listener.playTimeDidChangedWithCurrentTime(position, TOTAL) }
        override fun setProp(propKey: String, propValue: Any): Boolean {
            if (propKey != "seekTo") return false
            val parts = propValue.toString().split('#')
            seekToTime(parts[0].toLong())
            if (parts[2] == "1" && !playing) play()
            return true
        }
        override fun call(method: String, params: String?) = Unit
    }

    private const val TOTAL = 10_000L
}
