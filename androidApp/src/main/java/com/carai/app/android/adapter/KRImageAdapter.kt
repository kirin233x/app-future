package com.carai.app.android.adapter

import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.target.Target
import com.bumptech.glide.request.transition.Transition
import com.tencent.kuikly.core.render.android.adapter.HRImageLoadOption
import com.tencent.kuikly.core.render.android.adapter.IKRImageAdapter

/**
 * 图片加载（共享层 AppImage 的 Android 落地）：Glide，自带内存 / 磁盘缓存。
 * 支持 http(s)、`file://`、`assets://`、`data:image` base64。失败回调 null，Kuikly 侧显示占位底色。
 */
class KRImageAdapter(context: Context) : IKRImageAdapter {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    override fun fetchDrawable(imageLoadOption: HRImageLoadOption, callback: (drawable: Drawable?) -> Unit) {
        // Glide 的 into 必须在主线程，而 Kuikly 可能在子线程调用
        if (Looper.myLooper() == Looper.getMainLooper()) load(imageLoadOption, callback) else main.post { load(imageLoadOption, callback) }
    }

    private fun load(option: HRImageLoadOption, callback: (Drawable?) -> Unit) {
        val src = if (option.isAssets()) "file:///android_asset/" + option.src.removePrefix(HRImageLoadOption.SCHEME_ASSETS) else option.src
        // 按控件大小解码，避免列表里加载原图占用过多内存；裁剪交给 ImageView 的 scaleType
        val sized = option.needResize && option.requestWidth > 0 && option.requestHeight > 0
        val width = if (sized) option.requestWidth else Target.SIZE_ORIGINAL
        val height = if (sized) option.requestHeight else Target.SIZE_ORIGINAL
        // 本地图片会出现在海报里，存成图片时要能画到普通画布上，硬件位图不行
        val request = Glide.with(appContext).load(src).let { if (src.startsWith("file:")) it.disallowHardwareConfig() else it }
        request.into(object : CustomTarget<Drawable>(width, height) {
            override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) = callback(resource)
            override fun onLoadFailed(errorDrawable: Drawable?) {
                Log.w("KRImageAdapter", "load failed: ${src.take(120)}")
                callback(null)
            }
            override fun onLoadCleared(placeholder: Drawable?) = Unit
        })
    }
}
