package com.carai.app.android.preview

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max

/** 两张截图的差别：[pixels] 是不一样的像素数，[picture] 从左到右是旧图、新图、红色标出差别 */
internal class BitmapDiff(val pixels: Int, val picture: Bitmap) {
    companion object {
        /** 只容忍换电脑带来的舍入误差。不能调大：白卡片在浅灰背景上，圆角变了颜色只差十几 */
        private const val TOLERANCE = 2

        fun of(old: Bitmap, new: Bitmap): BitmapDiff {
            val w = max(old.width, new.width)
            val h = max(old.height, new.height)
            val picture = Bitmap.createBitmap(w * 3 + 20, h, Bitmap.Config.ARGB_8888)
            Canvas(picture).run { drawBitmap(old, 0f, 0f, null); drawBitmap(new, w + 10f, 0f, null); drawBitmap(new, 2 * w + 20f, 0f, null) }
            var pixels = 0
            for (y in 0 until h) for (x in 0 until w) {
                val same = x < old.width && x < new.width && y < old.height && y < new.height && near(old.getPixel(x, y), new.getPixel(x, y))
                if (!same) { pixels++; picture.setPixel(2 * w + 20 + x, y, Color.RED) }
            }
            return BitmapDiff(pixels, picture)
        }

        private fun near(a: Int, b: Int) =
            abs(Color.red(a) - Color.red(b)) <= TOLERANCE && abs(Color.green(a) - Color.green(b)) <= TOLERANCE && abs(Color.blue(a) - Color.blue(b)) <= TOLERANCE
    }
}
