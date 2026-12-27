package com.carai.app.android.adapter

import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.target.Target
import com.bumptech.glide.request.transition.Transition
import com.tencent.kuikly.core.render.android.adapter.HRImageLoadOption
import com.tencent.kuikly.core.render.android.adapter.IKRImageAdapter
import kotlin.math.sqrt
import org.json.JSONObject

/**
 * 图片加载（共享层 AppImage 的 Android 落地）：Glide，自带内存 / 磁盘缓存，相同图片同时要只下载一次。
 * 支持 http(s)、`file://`、`assets://`、`data:image` base64。失败回调 null，Kuikly 侧显示占位底色。
 *
 * 按控件大小解码，规则见 [FitView]。`imageLoadOption.needResize` 不能用：Compose 的图片总是监听尺寸，它一直是 false，会全部按原图解码。
 */
class KRImageAdapter(context: Context) : IKRImageAdapter {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    override fun fetchDrawable(imageLoadOption: HRImageLoadOption, callback: (drawable: Drawable?) -> Unit) = fetchDrawable(imageLoadOption, null, callback)

    override fun fetchDrawable(imageLoadOption: HRImageLoadOption, imageParams: JSONObject?, callback: (drawable: Drawable?) -> Unit) {
        // 会放大看的（大图预览）按控件的几倍解码
        val zoom = imageParams?.optInt("zoom", 1) ?: 1
        // Glide 的 into 必须在主线程，而 Kuikly 可能在子线程调用
        if (Looper.myLooper() == Looper.getMainLooper()) load(imageLoadOption, zoom, callback) else main.post { load(imageLoadOption, zoom, callback) }
    }

    private fun load(option: HRImageLoadOption, zoom: Int, callback: (Drawable?) -> Unit) {
        val src = if (option.isAssets()) "file:///android_asset/" + option.src.removePrefix(HRImageLoadOption.SCHEME_ASSETS) else option.src
        // 高度由图片撑开的，这时还没有大小：按原图解码，只受总像素限制
        val sized = option.requestWidth > 0 && option.requestHeight > 0
        val width = if (sized) option.requestWidth * zoom else Target.SIZE_ORIGINAL
        val height = if (sized) option.requestHeight * zoom else Target.SIZE_ORIGINAL
        // 本地图片会出现在海报里，存成图片时要能画到普通画布上，硬件位图不行
        val request = Glide.with(appContext).load(src).downsample(FitView).let { if (src.startsWith("file:")) it.disallowHardwareConfig() else it }
        request.into(object : CustomTarget<Drawable>(width, height) {
            override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) = callback(resource)
            override fun onLoadFailed(errorDrawable: Drawable?) {
                Log.w("KRImageAdapter", "load failed: ${src.take(120)}")
                callback(null)
            }
            override fun onLoadCleared(placeholder: Drawable?) = Unit
        })
    }

    /** 两边都不小于控件（裁剪铺满时才清楚），小图不放大，再大也不超过 [MAX_PIXELS] */
    internal object FitView : DownsampleStrategy() {
        override fun getScaleFactor(sourceWidth: Int, sourceHeight: Int, requestedWidth: Int, requestedHeight: Int): Float {
            val cover = maxOf(requestedWidth / sourceWidth.toFloat(), requestedHeight / sourceHeight.toFloat())
            val budget = sqrt(MAX_PIXELS / (sourceWidth.toFloat() * sourceHeight))
            return minOf(1f, cover, budget)
        }

        override fun getSampleSizeRounding(sourceWidth: Int, sourceHeight: Int, requestedWidth: Int, requestedHeight: Int) = SampleSizeRounding.QUALITY
    }

    internal companion object {
        /** 约 48 MB。系统画超过 100 MB 的位图会直接崩溃 */
        const val MAX_PIXELS = 12_000_000
    }
}
