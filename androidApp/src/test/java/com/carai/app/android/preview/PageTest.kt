package com.carai.app.android.preview

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.theme.ThemeManager
import com.carai.app.core.theme.ThemeMode
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.ui.runtime.AppRuntime
import com.tencent.kuikly.core.render.android.adapter.HRImageLoadOption
import com.tencent.kuikly.core.render.android.adapter.IKRImageAdapter
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderAdapterManager
import com.tencent.kuikly.core.render.android.expand.component.KRTextFieldView
import com.tencent.kuikly.core.render.android.expand.module.KeyboardStatusListener
import org.json.JSONObject
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** 界面测试的公共部分：打开真实页面、推进时间、模拟手势。JVM 上用 Robolectric 跑，不需要手机 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi", shadows = [ShadowMMKV::class], instrumentedPackages = ["com.tencent.mmkv"])
internal abstract class PageTest {
    protected fun recordImages(onLoad: (src: String, params: JSONObject?) -> Unit) {
        KuiklyRenderAdapterManager.krImageAdapter = object : IKRImageAdapter {
            override fun fetchDrawable(imageLoadOption: HRImageLoadOption, callback: (drawable: Drawable?) -> Unit) = error("应当走带参数的方法")
            override fun fetchDrawable(imageLoadOption: HRImageLoadOption, imageParams: JSONObject?, callback: (drawable: Drawable?) -> Unit) {
                onLoad(imageLoadOption.src, imageParams)
                PlaceholderImages.fetchDrawable(imageLoadOption, callback)
            }
        }
    }

    /** 没选中的 Tab 移到了屏幕右边很远的地方 */
    protected fun View.isOffScreen(root: View) = IntArray(2).also(::getLocationInWindow)[0] >= root.width * 3

    protected fun images(v: View): List<ImageView> = listOfNotNull((v as? ImageView)?.takeIf { it.drawable != null }) + if (v is ViewGroup) (0 until v.childCount).flatMap { images(v.getChildAt(it)) } else emptyList()

    protected fun tapTab(root: View, index: Int) {
        val d = root.resources.displayMetrics
        // 四个 Tab 的胶囊，右边是助手圆钮：两侧各留 16，间隔 10，圆钮 62
        val x = 16 + (root.width / d.density - 32 - 72) / 4 * (index + 0.5f)
        val y = root.height / d.density - 40
        gesture(root, x, y, x, y, 60)
    }

    /** @param album false = 没有相册权限 */
    protected fun prepare(album: Boolean = true) {
        FakeAlbum.install()
        if (album) FakeAlbum.allow(RuntimeEnvironment.getApplication())
        // Kuikly 每帧注册 vsync：必须手动推进时钟，否则主线程永远不空闲
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME))
        ShadowLog.stream = System.out
        KuiklyRenderAdapterManager.krImageAdapter = PlaceholderImages
        KuiklyRenderAdapterManager.krVideoViewAdapter = PlaceholderVideos
        val graph = AppRuntime.graph
        // 每个测试是新的 Application，共享层还是同一份：重新订阅，系统状态才会从新的这个来
        graph.core.observeSystem()
        // 开屏图会盖住主页。能不能弹取决于这台机器下不下得到图，所以先占掉这次机会
        graph.promotions.takeSplash()
        // 活动弹窗会挡住主页，预览时不弹；要看弹窗用 component_demo?id=image_popup
        CoroutineScope(Dispatchers.Unconfined).launch { graph.promotions.popup.filterNotNull().collect(graph.promotions::onPopupShown) }
        if (System.getProperty("preview.guest") != "1") {
            graph.agreements.accept(Agreements.PRIVACY)
            graph.sessionManager.login(Session("preview", user = User("u1", "预览用户", "13800138000")))
            Agreements.all.forEach { graph.agreements.accept(it) }
        }
        // 引导会盖住爱车页，要看引导用 component_demo?id=guide
        graph.core.seen.mark("car.header", 5)
        graph.core.theme.setMode(if (System.getProperty("preview.theme") == "dark") ThemeMode.DARK else ThemeMode.LIGHT)
        // 不跟随运行环境的语言和字号，截图才稳定
        graph.core.i18n.select(AppLanguage.of(System.getProperty("preview.lang")) ?: AppLanguage.DEFAULT)
        graph.core.theme.setSkin(System.getProperty("preview.skin") ?: ThemeManager.DEFAULT_SKIN)
        graph.core.theme.setFontSize(FontSizeMode.of(System.getProperty("preview.font") ?: FontSizeMode.STANDARD.id))
    }

    protected fun resize(controller: org.robolectric.android.controller.ActivityController<KuiklyRenderActivity>, w: Int, h: Int) {
        RuntimeEnvironment.setQualifiers("+w${w}dp-h${h}dp-${if (w > h) "land" else "port"}")
        // 不用 controller.configurationChange：它会把 windowConfiguration 的变化也算上而重建页面，真机按 manifest 的 configChanges 只回调
        val activity = controller.get()
        val app = activity.application.resources
        @Suppress("DEPRECATION") activity.resources.updateConfiguration(app.configuration, app.displayMetrics)
        activity.onConfigurationChanged(app.configuration)
        // Robolectric 的窗口不会跟着配置变，显式指定大小
        val d = activity.resources.displayMetrics.density
        activity.window.setLayout((w * d).toInt(), (h * d).toInt())
        advance(FRAME * 3)
        println("RESIZE ${w}x$h → ${activity.window.decorView.width / d}x${activity.window.decorView.height / d}")
    }

    protected fun fold(activity: KuiklyRenderActivity, args: List<String>) {
        val rect = args.drop(1).map { it.toFloat() } + List(4) { 0f }
        activity.sendFold(args[0], rect[0], rect[1], rect[2], rect[3])
    }

    /** 推进虚拟时间；每帧让出一点真实时间，等 Kuikly 线程把这一帧处理完 */
    protected fun advance(ms: Long) = repeat((ms / FRAME).toInt().coerceAtLeast(1)) {
        val start = System.nanoTime()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME))
        val main = System.nanoTime() - start
        Thread.sleep(if (perf == null) 6 else 14)
        perf?.endFrame(main)
    }

    /** 等到 [done]，最多 20 秒真实时间。模拟请求和协程的 delay 用真实时间，[advance] 推进的是虚拟时间：机器越快，固定的时长越不够 */
    protected fun advanceUntil(done: () -> Boolean) {
        val deadline = System.nanoTime() + 20_000_000_000
        while (!done() && System.nanoTime() < deadline) advance(100)
    }

    protected var keyboard = 0

    protected fun fields(v: View): List<KRTextFieldView> = listOfNotNull(v as? KRTextFieldView) + if (v is ViewGroup) (0 until v.childCount).flatMap { fields(v.getChildAt(it)) } else emptyList()

    /** 真机上由系统键盘触发，这里直接通知页面里的每个输入框 */
    protected fun reportKeyboard(root: View, height: Int) = fields(root).forEach { v ->
        val listener = KRTextFieldView::class.java.getDeclaredField("keyboardStatusListener").apply { isAccessible = true }.get(v) as? KeyboardStatusListener
        // 没有监听说明这个输入框没挂 reportKeyboard，真机上会被键盘挡住
        if (listener == null) println("PREVIEW 警告：有输入框没有监听键盘高度")
        listener?.onHeightChanged((height * v.resources.displayMetrics.density).toInt())
    }

    protected var perf: FrameMeter? = null
    protected var held = floatArrayOf(0f, 0f)
    protected var heldSince = 0L

    protected fun touch(root: View, action: Int, x: Float, y: Float) {
        val d = root.resources.displayMetrics.density
        if (action == MotionEvent.ACTION_DOWN) heldSince = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(heldSince, SystemClock.uptimeMillis(), action, x * d, y * d, 0)
        root.dispatchTouchEvent(e)
        e.recycle()
        advance(FRAME)
    }

    /**
     * 滑动或点击，用时 [duration] 毫秒，真实时间也至少这么久：下拉刷新用真实时间分辨是拉还是甩，
     * 而前面跑过的测试越多 JVM 越快，只推进虚拟时间的话，慢慢拉会被当成一甩。
     */
    protected fun gesture(root: View, x1: Float, y1: Float, x2: Float, y2: Float, duration: Long, release: Boolean = true) {
        val d = root.resources.displayMetrics.density
        val down = SystemClock.uptimeMillis()
        var frameEnd = System.nanoTime()
        fun send(action: Int, x: Float, y: Float) {
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x * d, y * d, 0)
            root.dispatchTouchEvent(e)
            e.recycle()
            advance(FRAME)
            frameEnd += FRAME * 1_000_000
            Thread.sleep(((frameEnd - System.nanoTime()) / 1_000_000).coerceAtLeast(0))
        }
        val steps = (duration / FRAME).toInt().coerceAtLeast(1)
        send(MotionEvent.ACTION_DOWN, x1, y1)
        if (x1 != x2 || y1 != y2) for (i in 1..steps) send(MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * i / steps, y1 + (y2 - y1) * i / steps)
        if (release) send(MotionEvent.ACTION_UP, x2, y2)
    }

    /** 看得见、能点的：续航旁边的「已上锁」只是文字，翻页组件裁掉的那一页看不见，都不算 */
    protected fun buttons(v: View, part: String): List<View> =
        listOfNotNull(v.takeIf { part in it.contentDescription?.toString().orEmpty() && it.getGlobalVisibleRect(Rect()) && AccessibilityNodeInfo.obtain().also(it::onInitializeAccessibilityNodeInfo).isClickable }) +
            ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { buttons(g.getChildAt(it), part) } }.orEmpty())

    protected fun center(root: View, v: View): Pair<Float, Float> {
        val d = root.resources.displayMetrics.density
        val (x, y) = IntArray(2).also(v::getLocationInWindow)
        return (x + v.width / 2) / d to (y + v.height / 2) / d
    }

    /** 名称是 [label] 的元素中心（dp） */
    protected fun position(root: View, label: String): Pair<Float, Float> {
        fun find(v: View): View? = if (v.contentDescription == label) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val v = checkNotNull(find(root)) { "找不到 $label" }
        val at = IntArray(2).also(v::getLocationInWindow)
        val d = root.resources.displayMetrics.density
        return (at[0] + v.width / 2) / d to (at[1] + v.height / 2) / d
    }

    /** 以 (x, y) 为中心，两指间距从 from 变到 to（dp） */
    protected fun pinch(root: View, x: Float, y: Float, from: Float, to: Float) {
        val d = root.resources.displayMetrics.density
        val down = SystemClock.uptimeMillis()
        val props = Array(2) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        fun send(action: Int, count: Int, gap: Float) {
            val coords = Array(count) { i -> MotionEvent.PointerCoords().apply { this.x = (x + (i * 2 - 1) * gap / 2) * d; this.y = y * d; pressure = 1f; size = 1f } }
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
            root.dispatchTouchEvent(e)
            e.recycle()
            advance(FRAME)
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(MotionEvent.ACTION_DOWN, 1, from)
        send(MotionEvent.ACTION_POINTER_DOWN or second, 2, from)
        for (i in 1..20) send(MotionEvent.ACTION_MOVE, 2, from + (to - from) * i / 20)
        send(MotionEvent.ACTION_POINTER_UP or second, 2, to)
        send(MotionEvent.ACTION_UP, 1, to)
    }

    protected fun screenshot(v: View): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        v.draw(canvas)
        val top = v.height - keyboard * v.resources.displayMetrics.density
        if (keyboard > 0) canvas.drawRect(0f, top, v.width.toFloat(), v.height.toFloat(), Paint().apply { color = 0xFFB0B4BC.toInt() })
        return b
    }

    protected fun save(v: View, name: String) = write(screenshot(v), File(System.getProperty("preview.out") ?: "build/previews", "$name.png"))

    protected fun write(b: Bitmap, f: File) {
        f.parentFile?.mkdirs()
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("PREVIEW ${f.absolutePath}")
    }

    companion object {
        const val FRAME = 16L
    }
}
