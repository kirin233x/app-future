package com.carai.app.android.preview

import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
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
        graph.core.network.simulateOffline(false)
        graph.car.unlockNotice.setEnabled(false)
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

    /** 看得见、能点的：续航旁边的「已上锁」只是文字，翻页组件裁掉的那一页看不见，都不算 */
    private fun buttons(part: String, v: View = root): List<View> =
        listOfNotNull(v.takeIf { part in it.contentDescription?.toString().orEmpty() && it.getGlobalVisibleRect(Rect()) && AccessibilityNodeInfo.obtain().also(it::onInitializeAccessibilityNodeInfo).isClickable }) +
            ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { buttons(part, g.getChildAt(it)) } }.orEmpty())

    private fun center(v: View): Pair<Float, Float> {
        val d = root.resources.displayMetrics.density
        val (x, y) = IntArray(2).also(v::getLocationInWindow)
        return (x + v.width / 2) / d to (y + v.height / 2) / d
    }

    private fun at(part: String) = center(checkNotNull(buttons(part).lastOrNull()) { "没有能点的「$part」：${labels()}" })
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
        val before = checkNotNull(graph.vehicles.status.value).acOn
        tap(if (before) "关闭空调" else "打开空调")
        advanceUntil { graph.vehicles.status.value?.acOn == !before }
        assertEquals(!before, graph.vehicles.status.value?.acOn)
        advance(1_000)
        tap("车内")
        assertTrue("没有弹出调温面板：${labels()}", labels().any { "升高温度" in it })
        tap("升高温度")
        assertTrue("${labels()}", labels().any { "24.5°C" in it })
    }

    @Test
    fun unlockFailuresShowTheNoticeHere() = home {
        graph.car.unlockNotice.setEnabled(true)
        graph.core.network.simulateOffline(true)
        repeat(2) { n ->
            tap("已上锁")
            tap("确定")
            advanceUntil { graph.vehicles.traces().count { it.detail.isNotEmpty() || it.cause != null } > n }
            advance(3_000)
        }
        advanceUntil { labels().any { "解锁失败了 2 次" in it } }
        assertTrue("${labels()}", labels().any { "解锁失败了 2 次" in it })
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
