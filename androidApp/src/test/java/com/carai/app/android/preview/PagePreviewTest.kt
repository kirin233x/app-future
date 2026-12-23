package com.carai.app.android.preview

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.core.theme.ThemeMode
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.ui.runtime.AppRuntime
import com.tencent.kuikly.core.render.android.adapter.HRImageLoadOption
import com.tencent.kuikly.core.render.android.adapter.IKRImageAdapter
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderAdapterManager
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.time.Duration

/** 在 JVM 上渲染真实的 Kuikly 页面并截图，不需要手机 / 模拟器。用法见 docs/guide/page-preview.md 与 scripts/preview.sh */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi", shadows = [ShadowMMKV::class, ShadowBlur::class], instrumentedPackages = ["com.tencent.mmkv", "com.tencent.kuikly.core.render.android.expand.component.blur"])
class PagePreviewTest {
    @Test
    fun capture() {
        val specs = System.getProperty("preview.pages")
        assumeTrue("未指定 -Ppreview.pages", !specs.isNullOrBlank())
        // Kuikly 每帧注册 vsync：必须手动推进时钟，否则主线程永远不空闲
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME))
        ShadowLog.stream = System.out
        KuiklyRenderAdapterManager.krImageAdapter = PlaceholderImages
        val graph = AppRuntime.graph
        if (System.getProperty("preview.guest") != "1") {
            graph.agreements.accept(Agreements.PRIVACY)
            graph.sessionManager.login(Session("preview", user = User("u1", "预览用户", "13800138000")))
            Agreements.all.forEach { graph.agreements.accept(it) }
        }
        graph.core.theme.setMode(if (System.getProperty("preview.theme") == "dark") ThemeMode.DARK else ThemeMode.LIGHT)
        specs!!.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach(::runSpec)
    }

    /** `页面?参数 动作 动作…`，动作见 docs/guide/page-preview.md */
    private fun runSpec(spec: String) {
        val parts = spec.split(" ").filter { it.isNotEmpty() }
        val page = parts[0].substringBefore('?')
        val data = JSONObject()
        parts[0].substringAfter('?', "").split('&').filter { '=' in it }.forEach { data.put(it.substringBefore('='), it.substringAfter('=')) }
        var name = parts[0].replace(Regex("[^A-Za-z0-9_]+"), "_")
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, page).putExtra(PageStack.EXTRA_PARAMS, data.toString())).setup()
        val root = controller.get().window.decorView
        advance(1600)
        var shots = 0
        parts.drop(1).forEach { action ->
            val arg = action.substringAfter(':', "")
            when (action.substringBefore(':')) {
                "tap" -> arg.split(',').map { it.toFloat() }.let { (x, y) -> gesture(root, x, y, x, y, 60) }
                "swipe" -> arg.split(',').map { it.toFloat() }.let { (x1, y1, x2, y2) -> gesture(root, x1, y1, x2, y2, 320) }
                // 按住不放：配合 wait / shot 看长按、拖动中途的样子，用 up 松手
                "down" -> arg.split(',').map { it.toFloat() }.let { (x, y) -> held = floatArrayOf(x, y); touch(root, MotionEvent.ACTION_DOWN, x, y) }
                "move" -> arg.split(',').map { it.toFloat() }.let { (x, y) ->
                    val (x0, y0) = held
                    for (i in 1..12) touch(root, MotionEvent.ACTION_MOVE, x0 + (x - x0) * i / 12, y0 + (y - y0) * i / 12)
                    held = floatArrayOf(x, y)
                }
                "up" -> touch(root, MotionEvent.ACTION_UP, held[0], held[1])
                "hold" -> arg.split(',').map { it.toFloat() }.let { (x1, y1, x2, y2) -> gesture(root, x1, y1, x2, y2, 320, release = false) }
                "wait" -> advance(arg.toLong())
                "back" -> { root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)); root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)); advance(FRAME) }
                "name" -> name = arg
                "shot" -> { save(root, "$name-${arg.ifEmpty { "${++shots}" }}"); shots++ }
                else -> error("未知动作 $action")
            }
        }
        if (shots == 0) save(root, name)
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 推进虚拟时间；每帧让出一点真实时间，等 Kuikly 线程把这一帧处理完 */
    private fun advance(ms: Long) = repeat((ms / FRAME).toInt().coerceAtLeast(1)) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME))
        Thread.sleep(6)
    }

    private var held = floatArrayOf(0f, 0f)
    private var heldSince = 0L

    private fun touch(root: View, action: Int, x: Float, y: Float) {
        val d = root.resources.displayMetrics.density
        if (action == MotionEvent.ACTION_DOWN) heldSince = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(heldSince, SystemClock.uptimeMillis(), action, x * d, y * d, 0)
        root.dispatchTouchEvent(e)
        e.recycle()
        advance(FRAME)
    }

    private fun gesture(root: View, x1: Float, y1: Float, x2: Float, y2: Float, duration: Long, release: Boolean = true) {
        val d = root.resources.displayMetrics.density
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float) {
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x * d, y * d, 0)
            root.dispatchTouchEvent(e)
            e.recycle()
            advance(FRAME)
        }
        val steps = (duration / FRAME).toInt().coerceAtLeast(1)
        send(MotionEvent.ACTION_DOWN, x1, y1)
        if (x1 != x2 || y1 != y2) for (i in 1..steps) send(MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * i / steps, y1 + (y2 - y1) * i / steps)
        if (release) send(MotionEvent.ACTION_UP, x2, y2)
    }

    private fun save(v: View, name: String) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val f = File(System.getProperty("preview.out") ?: "build/previews", "$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("PREVIEW ${f.absolutePath}")
    }

    private companion object { const val FRAME = 16L }
}

/** 预览不联网：按 URL 生成稳定的渐变色块代替图片 */
private object PlaceholderImages : IKRImageAdapter {
    override fun fetchDrawable(imageLoadOption: HRImageLoadOption, callback: (drawable: Drawable?) -> Unit) {
        val hue = (imageLoadOption.src.hashCode() and 0xffff) % 360f
        val b = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        val colors = intArrayOf(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.35f, 0.85f)), android.graphics.Color.HSVToColor(floatArrayOf((hue + 40) % 360, 0.55f, 0.6f)))
        Canvas(b).drawRect(0f, 0f, 300f, 200f, Paint().apply { shader = LinearGradient(0f, 0f, 300f, 200f, colors, null, Shader.TileMode.CLAMP) })
        callback(BitmapDrawable(null, b))
    }
}
