package com.carai.app.android.preview

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.lifecycle.MemoryLevel
import com.carai.app.core.lifecycle.MemoryPressure
import com.carai.app.core.storage.KvIds
import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.theme.ThemeManager
import com.carai.app.core.theme.ThemeMode
import com.carai.app.core.tracker.MemoryTrackerProvider
import com.carai.app.core.tracker.TrackType
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.ui.runtime.AppRuntime
import com.tencent.kuikly.core.render.android.adapter.HRImageLoadOption
import com.tencent.kuikly.core.render.android.adapter.IKRImageAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRVideoView
import com.tencent.kuikly.core.render.android.adapter.IKRVideoViewAdapter
import com.tencent.kuikly.core.render.android.adapter.IKRVideoViewListener
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderAdapterManager
import com.tencent.kuikly.core.render.android.expand.component.KRTextFieldView
import com.tencent.kuikly.core.render.android.expand.component.KRVideoPlayState
import com.tencent.kuikly.core.render.android.expand.component.KRVideoViewContentMode
import com.tencent.kuikly.core.render.android.expand.module.KeyboardStatusListener
import org.json.JSONObject
import org.junit.Assert.assertTrue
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals

/** 在 JVM 上渲染真实的 Kuikly 页面并截图，不需要手机 / 模拟器。用法见 docs/guide/page-preview.md 与 scripts/preview.sh */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi", shadows = [ShadowMMKV::class], instrumentedPackages = ["com.tencent.mmkv"])
class PagePreviewTest {
    @Test
    fun capture() {
        val specs = System.getProperty("preview.pages")
        assumeTrue("未指定 -Ppreview.pages", !specs.isNullOrBlank())
        prepare()
        specs!!.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach(::runSpec)
    }

    /** 键盘弹起后，页面底部的输入框要露在键盘上方，收起后恢复原位 */
    @Test
    fun keyboardDoesNotCoverTheField() {
        prepare()
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "feedback").putExtra(PageStack.EXTRA_PARAMS, "{}")).setup()
        val root = controller.get().window.decorView
        advance(1600)
        val field = fields(root).last()
        val density = root.resources.displayMetrics.density
        fun bottom() = IntArray(2).also(field::getLocationInWindow)[1] / density + field.height / density
        val before = bottom()
        gesture(root, 180f, before - 8, 180f, before - 8, 60)
        reportKeyboard(root, 330)
        advance(1200)
        assertTrue("输入框底边 ${bottom()} 被键盘盖住", bottom() < root.height / density - 330)
        reportKeyboard(root, 0)
        advance(900)
        assertTrue("键盘收起后页面没有恢复", root.height / density - 330 < bottom())
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 内存告急：没选中的 Tab 放掉图片，当前 Tab 不受影响；压力缓解后不会一起重新加载，切回去才加载 */
    @Test
    fun hiddenTabReleasesItsImagesUnderMemoryPressure() {
        prepare()
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home").putExtra(PageStack.EXTRA_PARAMS, """{"tab":"community"}""")).setup()
        val root = controller.get().window.decorView
        advance(3200)
        val community = images(root)
        assertTrue("社区有图片", community.size > 5)
        tapTab(root, 1)
        advance(2500)
        val mall = (images(root) - community.toSet()).filter { !it.isOffScreen(root) }
        assertTrue("精选有图片", mall.isNotEmpty())
        // 计时跟随虚拟时钟
        AppRuntime.graph.core.memory.scope = CoroutineScope(Dispatchers.Main)
        AppRuntime.graph.core.memory.update(MemoryLevel.CRITICAL)
        advance(600)
        val kept = images(root)
        assertTrue("看不见的还留着", kept.none { it in community || it.isOffScreen(root) })
        assertTrue("当前 Tab 的图片不能动", kept.containsAll(mall))
        advance(MemoryPressure.HOLD_MS + 500)
        assertEquals(MemoryLevel.NORMAL, AppRuntime.graph.core.memory.level.value)
        assertTrue("缓解后不重新加载看不见的", images(root).none { it.isOffScreen(root) })
        tapTab(root, 0)
        advance(1200)
        assertTrue("切回来要重新显示", images(root).count { !it.isOffScreen(root) } >= community.size - 2)
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 真实首页：滑过去的、切走的 Tab、弹层下面的不算看到，停住看的才算 */
    @Test
    fun onlyPostsTheUserStoppedAtAreExposed() {
        prepare()
        val events = MemoryTrackerProvider()
        AppRuntime.graph.core.tracker.addProvider(events)
        fun exposed(prefix: String) = events.events.filter { it.type == TrackType.EXPOSURE && it.name == "post" }
            .flatMap { (it.params["ids"] as String).split(',') }.filter { it.startsWith(prefix) }.map { it.substringAfterLast('-').toInt() }
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home").putExtra(PageStack.EXTRA_PARAMS, """{"tab":"community"}""")).setup()
        val root = controller.get().window.decorView
        // 停留时间按真实时钟算，每帧约 6 毫秒
        advance(DWELL)
        val first = exposed("recommend")
        assertTrue("首屏 $first", first.isNotEmpty() && first.max() < 10)

        repeat(4) { gesture(root, 200f, 640f, 200f, 160f, 120); advance(100) }
        advance(DWELL)
        val stopped = exposed("recommend") - first.toSet()
        assertTrue("停下的地方 $stopped", stopped.isNotEmpty() && stopped.min() > first.max() + 10)
        assertEquals("每条只算一次", exposed("recommend").distinct(), exposed("recommend"))

        // 资讯：还没看够 1 秒就点开大图
        gesture(root, 330f, 95f, 330f, 95f, 60)
        advance(700)
        gesture(root, 100f, 320f, 100f, 320f, 60)
        advance(DWELL)
        assertTrue("大图下面的 ${exposed("news")}", exposed("news").isEmpty())
        gesture(root, 100f, 420f, 100f, 420f, 60)
        advance(DWELL)
        assertTrue("关掉大图后", 0 in exposed("news"))

        tapTab(root, 1)
        val before = events.events.count { it.name == "post" }
        advance(DWELL)
        assertEquals("切走以后", before, events.events.count { it.name == "post" })
        assertTrue("轮播图", events.events.any { it.name == "mall_banner" })
        controller.pause().stop().destroy()
        advance(100)
    }

    @Test
    fun imagesTellTheHostHowLargeTheyAre() {
        prepare()
        val sizes = mutableListOf<JSONObject?>()
        recordImages { _, params -> sizes += params }
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home").putExtra(PageStack.EXTRA_PARAMS, """{"tab":"community"}""")).setup()
        advance(3_000)
        val density = controller.get().resources.displayMetrics.density
        assertTrue("一张图都没有", sizes.size > 3)
        // 每次加载前就已经有大小；头像是像素，不是 dp
        assertTrue("$sizes", sizes.all { it != null && it.getInt("zoom") == 1 })
        val sized = sizes.filterNotNull().filter { it.has("width") }
        assertTrue("$sizes", sized.any { it.getInt("width") > 100 * density })
        assertTrue("$sizes", sized.all { it.getInt("width") <= controller.get().window.decorView.width })
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 往下滑时下一屏的封面先下好；往回滑不再下载 */
    @Test
    fun coversAreReadyBeforeTheyAppear() {
        prepare()
        AppRuntime.graph.core.imagePrefetch.forget()
        val prefetched = linkedSetOf<String>()
        val shown = linkedSetOf<String>()
        var ready = 0
        recordImages { src, params ->
            // 预取用 1 dp 的控件
            if ((params?.optInt("width") ?: 0) in 1..4) prefetched += src
            else if (shown.add(src) && src in prefetched) ready++
        }
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home").putExtra(PageStack.EXTRA_PARAMS, """{"tab":"community"}""")).setup()
        val root = controller.get().window.decorView
        advance(3_000)
        assertTrue("首屏出来后开始", prefetched.isNotEmpty())
        shown.clear()
        repeat(4) { gesture(root, 200f, 640f, 200f, 300f, 300); advance(2_500) }
        val covers = shown.filter { "/recommend-" in it }
        println("PREFETCH ${prefetched.size} shown=${covers.size} ready=$ready unused=${(prefetched - shown).size}")
        assertTrue("提前下好的 $ready / ${covers.size}，用不上的 ${prefetched - shown}", ready >= covers.size / 2 && covers.size >= 8)
        val before = prefetched.size
        repeat(3) { gesture(root, 200f, 300f, 200f, 640f, 300); advance(300) }
        assertEquals("往回滑", before, prefetched.size)
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 折叠展开、系统重建、进程被杀，都回到刚才看的那条帖子 */
    @Test
    fun comesBackToTheSamePost() {
        prepare()
        fun open(saved: Bundle? = null) = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home").putExtra(PageStack.EXTRA_PARAMS, "{}")).let { if (saved == null) it.setup() else it.setup(saved) }
        // 存盘的内容就是界面上的位置
        fun saved(): JSONObject {
            AppRuntime.graph.core.restore.save()
            return JSONObject(AppRuntime.graph.core.kv(KvIds.RECENT).getString("page_restore")).getJSONObject("values")
        }
        fun top() = JSONObject(saved().getString("community.recommend")).let { it.getString("id") to it.getInt("offset") }
        var controller = open()
        advance(2_000)
        var root = controller.get().window.decorView
        tapTab(root, 0)
        advance(3_000)
        repeat(3) { gesture(root, 200f, 640f, 200f, 260f, 200); advance(1_500) }
        val before = top()
        assertTrue("$before", before.first.substringAfterLast('-').toInt() > 4)

        resize(controller, 890, 626)
        advance(1_500)
        assertEquals("展开后", before.first, top().first)
        resize(controller, 390, 844)
        advance(1_500)
        assertEquals("折叠后", before.first, top().first)

        controller.pause().stop().destroy()
        advance(100)
        controller = open(Bundle())
        advance(5_000)
        assertEquals("community", saved().getString("main.tab"))
        assertEquals("重建后", before, top())
        controller.pause().stop().destroy()
        advance(100)

        // 用户自己重新打开的，从头开始
        controller = open()
        advance(3_000)
        assertEquals("car", saved().getString("main.tab"))
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 首次进爱车页出现引导，看完就不再出现；切走时不出现，也不算看过 */
    @Test
    fun guideShowsOnce() {
        prepare()
        val seen = AppRuntime.graph.core.kv(KvIds.RECENT)
        fun open(tab: String) = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home").putExtra(PageStack.EXTRA_PARAMS, "{\"tab\":\"$tab\"}")).setup()
        fun View.shows(text: String): Boolean = contentDescription?.contains(text) == true || this is ViewGroup && (0 until childCount).any { getChildAt(it).shows(text) }
        seen.putString("seen.u1", "{}")
        var controller = open("community")
        advance(3_000)
        assertEquals("看不到爱车页时不出现", "{}", seen.getString("seen.u1"))
        controller.pause().stop().destroy()
        advance(100)

        controller = open("car")
        advance(3_000)
        val root = controller.get().window.decorView
        assertTrue("第一步", root.shows("切换车辆"))
        gesture(root, 300f, 500f, 300f, 500f, 60)
        advance(800)
        assertTrue("第二步", root.shows("直接说要做什么") && !root.shows("切换车辆"))
        gesture(root, 300f, 500f, 300f, 500f, 60)
        advance(800)
        assertTrue("看完关掉", !root.shows("直接说要做什么"))
        assertTrue(seen.getString("seen.u1").orEmpty().contains("car.header"))
        controller.pause().stop().destroy()
        advance(100)
    }

    private fun recordImages(onLoad: (src: String, params: JSONObject?) -> Unit) {
        KuiklyRenderAdapterManager.krImageAdapter = object : IKRImageAdapter {
            override fun fetchDrawable(imageLoadOption: HRImageLoadOption, callback: (drawable: Drawable?) -> Unit) = error("应当走带参数的方法")
            override fun fetchDrawable(imageLoadOption: HRImageLoadOption, imageParams: JSONObject?, callback: (drawable: Drawable?) -> Unit) {
                onLoad(imageLoadOption.src, imageParams)
                PlaceholderImages.fetchDrawable(imageLoadOption, callback)
            }
        }
    }

    /** 没选中的 Tab 移到了屏幕右边很远的地方 */
    private fun View.isOffScreen(root: View) = IntArray(2).also(::getLocationInWindow)[0] >= root.width * 3

    private fun images(v: View): List<ImageView> = listOfNotNull((v as? ImageView)?.takeIf { it.drawable != null }) + if (v is ViewGroup) (0 until v.childCount).flatMap { images(v.getChildAt(it)) } else emptyList()

    private fun tapTab(root: View, index: Int) {
        val d = root.resources.displayMetrics
        val x = root.width / d.density / 5 * (index + 0.5f)
        val y = root.height / d.density - 40
        gesture(root, x, y, x, y, 60)
    }

    private fun prepare() {
        // Kuikly 每帧注册 vsync：必须手动推进时钟，否则主线程永远不空闲
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME))
        ShadowLog.stream = System.out
        KuiklyRenderAdapterManager.krImageAdapter = PlaceholderImages
        KuiklyRenderAdapterManager.krVideoViewAdapter = PlaceholderVideos
        val graph = AppRuntime.graph
        // 活动弹窗会挡住主页，预览时不弹；要看弹窗用 component_demo?id=image_popup
        CoroutineScope(Dispatchers.Unconfined).launch { graph.promotions.popup.filterNotNull().collect(graph.promotions::onPopupShown) }
        if (System.getProperty("preview.guest") != "1") {
            graph.agreements.accept(Agreements.PRIVACY)
            graph.sessionManager.login(Session("preview", user = User("u1", "预览用户", "13800138000")))
            Agreements.all.forEach { graph.agreements.accept(it) }
        }
        // 引导会盖住爱车页，要看引导用 component_demo?id=guide
        graph.core.seen.mark("car.header")
        graph.core.theme.setMode(if (System.getProperty("preview.theme") == "dark") ThemeMode.DARK else ThemeMode.LIGHT)
        // 不跟随运行环境的语言和字号，截图才稳定
        graph.core.i18n.select(AppLanguage.of(System.getProperty("preview.lang")) ?: AppLanguage.DEFAULT)
        graph.core.theme.setSkin(System.getProperty("preview.skin") ?: ThemeManager.DEFAULT_SKIN)
        graph.core.theme.setFontSize(FontSizeMode.of(System.getProperty("preview.font") ?: FontSizeMode.STANDARD.id))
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
        System.getProperty("preview.size")?.takeIf { it.isNotBlank() }?.let { val (w, h) = it.split('x').map(String::toInt); resize(controller, w, h) }
        advance(1600)
        var shots = 0
        keyboard = 0
        AppRuntime.graph.core.network.simulateOffline(false)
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
                "pinch" -> arg.split(',').map { it.toFloat() }.let { (x, y, from, to) -> pinch(root, x, y, from, to) }
                "wait" -> advance(arg.toLong())
                // 模拟折叠 / 展开 / 旋转：size:890x626；fold:half,x,y,w,h 上报铰链（dp）
                "size" -> { val (w, h) = arg.split('x').map { it.toInt() }; resize(controller, w, h); advance(400) }
                "fold" -> { fold(controller.get(), arg.split(',')); advance(200) }
                // 模拟软键盘：keyboard:300 弹起 300dp（截图里画成灰块），keyboard:0 收起。先 tap 输入框再用
                "keyboard" -> { keyboard = arg.toInt(); reportKeyboard(root, keyboard); advance(900) }
                // 分段计量每帧开销：perf:名称 开始一段，perf 结束并打印
                "perf" -> { perf?.report(); perf = if (arg.isEmpty()) null else FrameMeter(arg) }
                "back" -> { root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)); root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)); advance(FRAME) }
                // 断网：offline:1 之后的请求都失败，offline:0 恢复
                "offline" -> AppRuntime.graph.core.network.simulateOffline(arg == "1")
                "name" -> name = arg
                "shot" -> { save(root, "$name-${arg.ifEmpty { "${++shots}" }}"); shots++ }
                else -> error("未知动作 $action")
            }
        }
        perf?.report()
        perf = null
        if (shots == 0) save(root, name)
        controller.pause().stop().destroy()
        advance(100)
    }

    private fun resize(controller: org.robolectric.android.controller.ActivityController<KuiklyRenderActivity>, w: Int, h: Int) {
        org.robolectric.RuntimeEnvironment.setQualifiers("+w${w}dp-h${h}dp-${if (w > h) "land" else "port"}")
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

    private fun fold(activity: KuiklyRenderActivity, args: List<String>) {
        val rect = args.drop(1).map { it.toFloat() } + List(4) { 0f }
        activity.sendFold(args[0], rect[0], rect[1], rect[2], rect[3])
    }

    /** 推进虚拟时间；每帧让出一点真实时间，等 Kuikly 线程把这一帧处理完 */
    private fun advance(ms: Long) = repeat((ms / FRAME).toInt().coerceAtLeast(1)) {
        val start = System.nanoTime()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME))
        val main = System.nanoTime() - start
        Thread.sleep(if (perf == null) 6 else 14)
        perf?.endFrame(main)
    }

    private var keyboard = 0

    private fun fields(v: View): List<KRTextFieldView> = listOfNotNull(v as? KRTextFieldView) + if (v is ViewGroup) (0 until v.childCount).flatMap { fields(v.getChildAt(it)) } else emptyList()

    /** 真机上由系统键盘触发，这里直接通知页面里的每个输入框 */
    private fun reportKeyboard(root: View, height: Int) = fields(root).forEach { v ->
        val listener = KRTextFieldView::class.java.getDeclaredField("keyboardStatusListener").apply { isAccessible = true }.get(v) as? KeyboardStatusListener
        // 没有监听说明这个输入框没挂 reportKeyboard，真机上会被键盘挡住
        if (listener == null) println("PREVIEW 警告：有输入框没有监听键盘高度")
        listener?.onHeightChanged((height * v.resources.displayMetrics.density).toInt())
    }

    private var perf: FrameMeter? = null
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

    /** 以 (x, y) 为中心，两指间距从 from 变到 to（dp） */
    private fun pinch(root: View, x: Float, y: Float, from: Float, to: Float) {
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

    private fun save(v: View, name: String) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        v.draw(canvas)
        val top = v.height - keyboard * v.resources.displayMetrics.density
        if (keyboard > 0) canvas.drawRect(0f, top, v.width.toFloat(), v.height.toFloat(), Paint().apply { color = 0xFFB0B4BC.toInt() })
        val f = File(System.getProperty("preview.out") ?: "build/previews", "$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("PREVIEW ${f.absolutePath}")
    }

    private companion object {
        const val FRAME = 16L
        const val DWELL = 13_000L
    }
}

/** 预览不联网：按 URL 生成稳定的渐变色块代替图片；文件名以 fail / loading 开头的分别模拟加载失败、一直加载中 */
private object PlaceholderImages : IKRImageAdapter {
    override fun fetchDrawable(imageLoadOption: HRImageLoadOption, callback: (drawable: Drawable?) -> Unit) {
        val name = imageLoadOption.src.substringAfterLast('/')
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
private object PlaceholderVideos : IKRVideoViewAdapter {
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
