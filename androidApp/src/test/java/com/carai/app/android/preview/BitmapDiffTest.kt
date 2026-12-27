package com.carai.app.android.preview

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 截图比较自己的测试：故意改一点，确认会被发现 */
internal class BitmapDiffTest : PageTest() {
    private fun card(color: Int = Color.rgb(45, 107, 255), left: Float = 20f, text: String = "预约到店", height: Int = 120) =
        Bitmap.createBitmap(300, height, Bitmap.Config.ARGB_8888).also { b ->
            Canvas(b).run {
                drawColor(Color.WHITE)
                drawRoundRect(left, 30f, left + 240, 80f, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
                drawText(text, left + 80, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE; textSize = 16f })
            }
        }

    private fun changed(new: Bitmap) = BitmapDiff.of(card(), new).pixels

    @Test
    fun findsWhatPeopleCanSee() {
        assertEquals("一样的", 0, changed(card()))
        assertEquals("舍入误差", 0, changed(card(Color.rgb(46, 108, 254))))
        assertTrue("换了颜色", changed(card(Color.rgb(45, 160, 90))) > 10_000)
        assertTrue("挪了 1 像素", changed(card(left = 21f)) > 50)
        assertTrue("改了一个字", changed(card(text = "预约到家")) > 20)
        assertTrue("变高了", changed(card(height = 140)) >= 300 * 20)
    }
}
