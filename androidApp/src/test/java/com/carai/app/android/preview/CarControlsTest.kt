package com.carai.app.android.preview

import android.content.Intent
import android.graphics.Color
import android.view.View
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.core.startup.LaunchGuard
import com.carai.app.core.startup.LaunchMode
import com.carai.app.ui.runtime.AppRuntime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 爱车页上的控车按钮、空调和位置卡片：不离开这一页就能用完 */
@Config(shadows = [NoFingerprint::class])
internal class CarControlsTest : PageTest() {
    private val graph get() = AppRuntime.graph
    private lateinit var activity: KuiklyRenderActivity
    private val root: View get() = activity.window.decorView

    @After
    fun restore() {
        graph.core.theme.setSkin("default")
    }

    private fun home(skin: String = "default", check: () -> Unit) {
        prepare()
        graph.core.theme.setSkin(skin)
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home").putExtra(PageStack.EXTRA_PARAMS, """{"tab":"car"}""")).setup()
        activity = controller.get()
        advanceUntil { labels().any { "座椅加热" in it } }
        advance(1_500)
        check()
        assertEquals("离开了爱车页", null, shadowOf(activity).nextStartedActivity)
        controller.pause().stop().destroy()
        advance(100)
    }

    private fun labels() = screenReaderNodes(root).map { it.label }

    private fun buttons(part: String) = buttons(root, part)
    private fun at(part: String) = center(root, checkNotNull(buttons(part).lastOrNull()) { "没有能点的「$part」：${labels()}" })
    private fun tap(part: String) {
        advanceUntil { buttons(part).isNotEmpty() }
        val (x, y) = at(part)
        gesture(root, x, y, x, y, 60)
        advance(800)
    }

    @Test
    fun controlsAreTwoRowsAndSwipeToTheNextPage() = home {
        val rows = listOf("已上锁", "车窗", "后备箱", "寻车", "座椅加热", "方向盘加热", "除霜", "电池预热").map { at(it).second.toInt() }.distinct()
        assertEquals("应当正好两排：$rows", 2, rows.size)
        assertTrue("第二页一开始就露出来了", buttons("哨兵模式").isEmpty())
        val y = at("座椅加热").second
        gesture(root, 340f, y, 60f, y, 300)
        advance(1_200)
        assertTrue("左滑没有翻页：${labels()}", buttons("哨兵模式").isNotEmpty() && buttons("座椅加热").isEmpty())
    }

    @Test
    fun theClimateCardSwitchesAndOpensThePanel() = home {
        // 上面有新车的付款提醒时，这张卡片在底部导航后面，先滚上来
        gesture(root, 200f, 560f, 200f, 380f, 300)
        advance(900)
        val before = checkNotNull(graph.vehicles.status.value).acOn
        tap(if (before) "关闭空调" else "打开空调")
        advanceUntil { graph.vehicles.status.value?.acOn == !before }
        assertEquals(!before, graph.vehicles.status.value?.acOn)
        advance(1_000)
        tap(if (before) "打开空调" else "关闭空调")
        advanceUntil { graph.vehicles.status.value?.acOn == before }
        assertEquals("再点一次没有反过来", before, graph.vehicles.status.value?.acOn)
        advance(1_000)
        tap("车内")
        assertTrue("没有弹出调温面板：${labels()}", labels().any { "升高温度" in it })
        tap("升高温度")
        assertTrue("${labels()}", labels().any { "24.5°C" in it })
    }

    /** 哨兵关掉后不再录像，要先确认；打开不用 */
    @Test
    fun turningOffSentryAsksFirst() = home {
        fun on() = "sentry" in graph.vehicles.status.value?.active.orEmpty()
        val y = at("座椅加热").second
        gesture(root, 340f, y, 60f, y, 300)
        advance(1_200)
        if (!on()) { tap("哨兵模式"); advanceUntil { on() }; advance(1_000) }
        tap("哨兵模式")
        advance(1_500)
        assertTrue("没有确认：${labels()}", labels().any { "确认" in it && "哨兵" in it })
        assertTrue("没有确认就关了", on())
        tap("确定")
        advanceUntil { !on() }
        assertTrue("确认后没有关", !on())
    }

    /** 连续崩溃后的最小首页不加载爱车页，控车放在面板里 */
    @Test
    fun safeModeStillControlsTheCar() {
        val guard = graph.core.launchGuard
        prepare()
        guard.simulate(LaunchGuard.UNSAFE + 1)
        guard.begin()
        try {
            assertEquals(LaunchMode.SAFE, guard.mode.value)
            val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home")).setup()
            activity = controller.get()
            tap("车辆控制")
            advanceUntil { buttons("座椅加热").isNotEmpty() }
            assertTrue("面板里没有控车按钮：${labels()}", buttons("车窗").isNotEmpty() && buttons("座椅加热").isNotEmpty())
            assertTrue("面板里没有空调：${labels()}", buttons("升高温度").isNotEmpty())
            controller.pause().stop().destroy()
            advance(100)
        } finally {
            guard.exitSafeMode()
        }
    }

    /** 没开着的按钮，图标跟着主题包变色 */
    @Test
    fun iconsFollowTheTheme() {
        fun blue(skin: String): Int {
            var count = 0
            home(skin) {
                val d = root.resources.displayMetrics.density
                val (x, y) = at("除霜").let { (x, y) -> (x * d).toInt() to (y * d).toInt() }
                val r = (14 * d).toInt()
                val shot = screenshot(root)
                for (i in x - r..x + r) for (j in y - r..y + r) shot.getPixel(i, j).let { if (Color.blue(it) - Color.red(it) > 100) count++ }
            }
            return count
        }
        assertEquals("黑白外观里不该有蓝色", 0, blue("default"))
        assertTrue("图标没有跟着主题变蓝", blue("blue") > 50)
    }
}
