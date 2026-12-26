package com.carai.app.android.widget

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.carai.app.android.R
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 真实加载小组件布局。加 `-Ppreview.out=目录` 会存一张 widget.png */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "xhdpi")
class HomeWidgetsTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private fun show(): View = HomeWidgets.render(context, "vehicle").apply(context, FrameLayout(context))
    private fun View.text(id: Int) = findViewById<TextView>(id).text.toString()

    @Test
    fun showsAHintUntilTheAppHasRun() {
        val v = show()
        assertEquals(View.VISIBLE, v.findViewById<View>(R.id.widget_hint).visibility)
        assertEquals(View.GONE, v.findViewById<View>(R.id.widget_body).visibility)
    }

    @Test
    fun showsWhatTheSharedLayerSent() {
        HomeWidgets.update(
            context, "vehicle",
            JSONObject("""{"title":"我的座驾","value":"486","unit":"km","progress":72,"progressText":"72%","status":"已上锁","footer":"更新于 10:32","hint":"","link":"carai://home?tab=car"}"""),
        )
        val v = show()
        assertEquals(View.VISIBLE, v.findViewById<View>(R.id.widget_body).visibility)
        assertEquals("486", v.text(R.id.widget_value))
        assertEquals("已上锁", v.text(R.id.widget_status))
        assertEquals(72, v.findViewById<ProgressBar>(R.id.widget_progress).progress)
        System.getProperty("preview.out")?.let { save(v, File(it, "widget.png")) }

        HomeWidgets.update(context, "vehicle", JSONObject("""{"hint":"登录后查看车况"}"""))
        val empty = show()
        assertEquals("登录后查看车况", empty.text(R.id.widget_hint))
        assertEquals(View.GONE, empty.findViewById<View>(R.id.widget_body).visibility)
    }

    private fun save(v: View, file: File) {
        val size = (155 * context.resources.displayMetrics.density).toInt()
        val spec = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
        v.measure(spec, spec)
        v.layout(0, 0, size, size)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bitmap))
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
