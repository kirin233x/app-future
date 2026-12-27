package com.carai.app.android.adapter

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.Looper
import android.util.Base64
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.tencent.kuikly.core.render.android.adapter.HRImageLoadOption
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 用真实文件和真实解码器检查解码出来的大小 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KRImageAdapterTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = File(context.cacheDir, "images").apply { mkdirs() }
    private val adapter = KRImageAdapter(context)

    @After
    fun tearDown() = Glide.tearDown()

    private fun image(name: String, width: Int, height: Int): File = File(dir, name).also { file ->
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565).apply { eraseColor(Color.RED) }
        @Suppress("DEPRECATION") val format = when { name.endsWith("webp") -> Bitmap.CompressFormat.WEBP; name.endsWith("png") -> Bitmap.CompressFormat.PNG; else -> Bitmap.CompressFormat.JPEG }
        file.outputStream().use { bitmap.compress(format, 80, it) }
        bitmap.recycle()
    }

    private fun load(file: File, width: Int, height: Int, params: JSONObject? = null): Drawable? {
        var result: Drawable? = null
        var done = false
        // needResize = false：和 Compose 图片实际传的一样
        adapter.fetchDrawable(HRImageLoadOption("file://${file.path}", width, height, false, ImageView.ScaleType.CENTER_CROP), params) { result = it; done = true }
        val end = System.currentTimeMillis() + 20_000
        while (!done && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertTrue("没有回调", done)
        return result
    }

    private fun size(d: Drawable?) = assertNotNull(d).let { d!!.intrinsicWidth to d.intrinsicHeight }

    @Test
    fun decodesNoMoreThanTheViewNeeds() {
        for (type in listOf("jpg", "png", "webp")) {
            assertEquals(type, 400 to 300, size(load(image("big.$type", 4000, 3000), 300, 300)))
            assertEquals("小图不放大 $type", 120 to 80, size(load(image("small.$type", 120, 80), 900, 900)))
        }
        val big = image("zoom.jpg", 4000, 3000)
        assertEquals("预览要能放大", 1200 to 900, size(load(big, 400, 300, JSONObject("""{"zoom":3}"""))))
    }

    @Test
    fun hugeImagesStayWithinTheBudget() {
        val long = image("long.jpg", 1000, 20_000)
        val (w, h) = size(load(long, 1080, 2340))
        assertTrue("$w x $h", w * h <= KRImageAdapter.MAX_PIXELS * 1.01 && w > 700)
        assertTrue("比例不变", h / w.toFloat() in 19.8f..20.2f)
        val (fw, fh) = size(load(long, 0, 0))
        assertTrue("还没有大小时也有上限 $fw x $fh", fw * fh <= KRImageAdapter.MAX_PIXELS * 1.01)
    }

    @Test
    fun brokenFilesFail() {
        assertNull(load(File(dir, "broken.jpg").apply { writeText("<html>login</html>") }, 100, 100))
        val whole = image("whole.jpg", 500, 500).readBytes()
        assertNull(load(File(dir, "header.jpg").apply { writeBytes(whole.copyOf(60)) }, 100, 100))
        assertNull(load(File(dir, "missing.jpg"), 100, 100))
    }

    @Test
    fun gifIsAnimated() {
        val file = File(dir, "a.gif").apply { writeBytes(Base64.decode(GIF, Base64.DEFAULT)) }
        assertTrue(load(file, 100, 100) is Animatable)
    }

    private companion object {
        /** 40×30，三帧 */
        const val GIF = "R0lGODlhKAAeAIEAAP8AAAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQACgAAACwAAAAAKAAeAAAIOgABCBxIsKDBgwgTKlzIsKHDhxAjSpxIsaLFixgzatzIsaPHjyBDihxJsqTJkyhTqlzJsqXLlzAxBgQAIfkEAQoAAQAsAAAAACgAHgCBAP8AAAAAAAAAAAAACDoAAQgcSLCgwYMIEypcyLChw4cQI0qcSLGixYsYM2rcyLGjx48gQ4ocSbKkyZMoU6pcybKly5cwMQYEACH5BAEKAAEALAAAAAAoAB4AgQAA/wAAAAAAAAAAAAg6AAEIHEiwoMGDCBMqXMiwocOHECNKnEixosWLGDNq3Mixo8ePIEOKHEmypMmTKFOqXMmypcuXMDEGBAA7"
    }
}
