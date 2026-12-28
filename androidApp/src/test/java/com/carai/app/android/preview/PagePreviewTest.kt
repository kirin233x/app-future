package com.carai.app.android.preview

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.core.config.Experiments
import com.carai.app.core.lifecycle.MemoryLevel
import com.carai.app.core.lifecycle.MemoryPressure
import com.carai.app.core.storage.KvIds
import com.carai.app.core.tracker.MemoryTrackerProvider
import com.carai.app.core.tracker.TrackType
import com.carai.app.domain.config.AppExperiments
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.ui.runtime.AppRuntime
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.robolectric.Robolectric
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** 在 JVM 上渲染真实的 Kuikly 页面并截图，不需要手机 / 模拟器。用法见 docs/guide/page-preview.md 与 scripts/preview.sh */
internal class PagePreviewTest : PageTest() {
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
        // 换个没用过的账号：实验曝光每个账号一次启动只报一次
        AppRuntime.graph.sessionManager.login(Session("exposure", user = User("exposure", "预览用户", "13800138000")))
        CoroutineScope(Dispatchers.Main).launch { AppRuntime.graph.remoteConfig.refresh() }
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home").putExtra(PageStack.EXTRA_PARAMS, """{"tab":"community"}""")).setup()
        val root = controller.get().window.decorView
        advance(600)
        fun experiments() = events.events.filter { it.name == "experiment_exposure" }.map { it.params["variant"] }
        assertTrue("打开了但还没看到帖子", experiments().isEmpty())
        // 停留时间按真实时钟算，每帧约 6 毫秒
        advance(DWELL)
        assertEquals("看到帖子才算进实验", listOf("grid"), experiments())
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

    /** 服务页的运营楼层：看到才算曝光，按钮打开预约页，后台关掉立刻消失 */
    @Test
    fun opsFloorOpensLinksAndCanBeTurnedOff() {
        prepare()
        val events = MemoryTrackerProvider()
        val graph = AppRuntime.graph
        graph.core.tracker.addProvider(events)
        val floor = Experiments.forceKey(AppExperiments.SERVICE_FLOOR).name
        graph.remoteConfig.override(floor, "on")
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home").putExtra(PageStack.EXTRA_PARAMS, """{"tab":"service"}""")).setup()
        val root = controller.get().window.decorView
        advance(1_600)
        fun shown() = screenReaderNodes(root).any { "冬季用车准备" in it.label }
        assertTrue("楼层", shown())
        advance(DWELL)
        assertEquals(1, events.events.count { it.type == TrackType.EXPOSURE && it.name == "service_floor" })

        shadowOf(RuntimeEnvironment.getApplication()).clearNextStartedActivities()
        gesture(root, 196f, 353f, 196f, 353f, 60)
        advance(300)
        assertEquals("booking", shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity?.getStringExtra(PageStack.EXTRA_PAGE))

        graph.remoteConfig.override(floor, "off")
        advance(300)
        assertTrue("关掉以后", !shown() && screenReaderNodes(root).any { "充电地图" in it.label })
        graph.remoteConfig.override(floor, null)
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
        // 往下滑时排好队的先下完，剩下的才是往回滑引起的
        var before: Int
        do { before = prefetched.size; advance(1_500) } while (prefetched.size != before)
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
        val root = controller.get().window.decorView
        advanceUntil { root.shows("切换车辆") }
        advance(500) // 出现动画
        assertTrue("第一步", root.shows("切换车辆"))
        gesture(root, 300f, 500f, 300f, 500f, 60)
        advance(800)
        assertTrue("第二步", root.shows("都在头像里") && !root.shows("切换车辆"))
        gesture(root, 300f, 500f, 300f, 500f, 60)
        advance(800)
        assertTrue("第三步", root.shows("直接说要做什么") && !root.shows("都在头像里"))
        gesture(root, 300f, 500f, 300f, 500f, 60)
        advance(800)
        assertTrue("看完关掉", !root.shows("直接说要做什么"))
        assertTrue(seen.getString("seen.u1").orEmpty().contains("car.header"))
        controller.pause().stop().destroy()
        advance(100)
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
                // 列出读屏软件能看到的元素
                "a11y" -> screenReaderNodes(root).forEach { println("A11Y $it") }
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

    private companion object {
        const val DWELL = 13_000L
    }
}
