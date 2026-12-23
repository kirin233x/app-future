package com.carai.app.android.preview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.tencent.kuikly.core.render.android.expand.component.blur.RenderScriptBlur
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** 毛玻璃在 JVM 上没有 RenderScript：预览时用两遍盒式模糊代替，让截图接近真机的磨砂效果 */
@Implements(RenderScriptBlur::class)
class ShadowBlur {
    @Implementation fun __constructor__(context: Context) = Unit

    @Implementation fun blur(bitmap: Bitmap, radius: Float): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val r = radius.toInt().coerceIn(1, 25) / 2 + 1
        var src = IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) }
        repeat(2) {
            src = pass(src, w, h, r, 1, 0)
            src = pass(src, w, h, r, 0, 1)
        }
        bitmap.setPixels(src, 0, w, 0, 0, w, h)
        return bitmap
    }

    @Implementation fun draw(canvas: Canvas, bitmap: Bitmap) = canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))

    @Implementation fun destroy() = Unit

    private fun pass(src: IntArray, w: Int, h: Int, r: Int, dx: Int, dy: Int) = IntArray(src.size) { i ->
        val sum = IntArray(4)
        for (k in -r..r) {
            val c = src[(i / w + k * dy).coerceIn(0, h - 1) * w + (i % w + k * dx).coerceIn(0, w - 1)]
            for (b in 0 until 4) sum[b] += (c ushr (b * 8)) and 0xff
        }
        val n = 2 * r + 1
        (0 until 4).fold(0) { acc, b -> acc or ((sum[b] / n) shl (b * 8)) }
    }
}
