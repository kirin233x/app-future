package com.carai.app.android.preview

import android.content.Intent
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.android.view.scene3d.FakeSceneRenderer
import com.carai.app.android.view.scene3d.KRScene3DView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** 爱车页和车辆控制页上的 3D 车，只有渲染是假的 */
internal class CarStageTest : PageTest() {
    private val original = KRScene3DView.createRenderer
    private lateinit var scene: FakeSceneRenderer
    private lateinit var surface: TextureView
    private lateinit var activity: KuiklyRenderActivity
    private val root: View get() = activity.window.decorView

    @After
    fun restore() { KRScene3DView.createRenderer = original }

    private fun open(page: String, params: String = "{}", size: Pair<Int, Int>? = null, ready: () -> Boolean, check: () -> Unit) {
        KRScene3DView.createRenderer = { s, _ -> surface = s; FakeSceneRenderer(s).also { scene = it } }
        prepare()
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, page).putExtra(PageStack.EXTRA_PARAMS, params)).setup()
        activity = controller.get()
        size?.let { (w, h) -> resize(controller, w, h) }
        advanceUntil(ready)
        advance(800)
        check()
        controller.pause().stop().destroy()
        advance(300)
    }

    private fun home(check: () -> Unit) = open("home", """{"tab":"car"}""", ready = { ::scene.isInitialized && "door_l" in scene.turned }, check = check)

    private fun control(size: Pair<Int, Int>? = null, check: () -> Unit) = open("vehicle_control", size = size, ready = { find("后备箱, 打开") != null }, check = check)

    private fun find(label: String, v: View = root): View? =
        if (v.contentDescription?.toString() == label) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(label, g.getChildAt(it)) } }

    private fun tap(label: String) {
        val (x, y) = position(root, label)
        gesture(root, x, y, x, y, 60)
        advance(300)
    }

    private fun box(v: View) = IntArray(2).also(v::getLocationInWindow).let { (x, y) -> android.graphics.Rect(x, y, x + v.width, y + v.height) }

    /** 车辆名那一行盖在画面上，画面铺到屏幕最上面 */
    @Test
    fun homeCarFillsTheTopAndTapOpensTheControls() = home {
        assertEquals("skybox", scene.backdrop)
        assertEquals(0, box(surface).top)
        assertEquals(root.width, surface.width)
        assertEquals("首页的车上没有控车文字", null, find("后备箱, 打开"))
        val at = box(surface)
        val d = root.resources.displayMetrics.density
        gesture(root, 196f, at.bottom / d - 120, 196f, at.bottom / d - 120, 60)
        advance(500)
        assertEquals("vehicle_control", shadowOf(activity).nextStartedActivity?.getStringExtra(PageStack.EXTRA_PAGE))
    }

    /** 手指放在车上，横着竖着滑都是转车，页面不动 */
    @Test
    fun swipingOnTheHomeCarTurnsIt() = home {
        val yaw = scene.orbit.yaw
        val pitch = scene.orbit.pitch
        gesture(root, 300f, 300f, 200f, 300f, 200)
        advance(1200)
        assertTrue("横着滑没有转车", scene.orbit.yaw != yaw)
        gesture(root, 200f, 250f, 200f, 330f, 200)
        advance(1200)
        assertTrue("竖着滑没有转车", scene.orbit.pitch != pitch)
        assertEquals("页面跟着滚了", 0, box(surface).top)
    }

    /** 盖在画面上的续航文字不挡手指 */
    @Test
    fun textOverTheCarDoesNotBlockTheFinger() = home {
        val yaw = scene.orbit.yaw
        val (x, y) = position(root, "预计续航")
        gesture(root, x, y, x + 120, y, 200)
        advance(1200)
        assertTrue(scene.orbit.yaw != yaw)
    }

    /** 手指放在卡片上是滚动，车跟着页面走；滑到底再回来还是同一个画面，没有重新加载 */
    @Test
    fun swipingOnTheCardsScrollsTheCarAway() = home {
        val first = scene
        val yaw = scene.orbit.yaw
        gesture(root, 200f, 640f, 200f, 540f, 300)
        advance(1200)
        val moved = box(surface).top
        assertTrue("车没有跟着页面走：$moved", moved < -100)
        repeat(4) { gesture(root, 200f, 700f, 200f, 200f, 200); advance(600) }
        assertTrue("没有滑出屏幕", box(surface).bottom < 0)
        repeat(6) { gesture(root, 200f, 250f, 200f, 700f, 200); advance(600) }
        assertEquals(0, box(surface).top)
        assertTrue("重新加载了", first === scene && !scene.destroyed)
        assertEquals(yaw, scene.orbit.yaw, 0f)
    }

    @Test
    fun calloutsSitAboveTheCarWithoutOverlapping() {
        listOf(null, 890 to 626).forEach { size -> control(size) { checkCallouts("$size") } }
    }

    private fun checkCallouts(case: String) {
        val labels = listOf("已上锁, 解锁", "车窗, 打开", climate(), "后备箱, 打开").map { box(checkNotNull(find(it)) { "$case 没有 $it" }) }.sortedBy { it.left }
        labels.zipWithNext { a, b -> assertTrue("$case 文字重叠 $a $b", a.right < b.left) }
        val stage = box(surface)
        val roof = stage.top + checkNotNull(scene.project(floatArrayOf(0f, 1.15f, 0f)))[1]
        labels.forEach { assertTrue("$case 文字压在车上：$it，车顶 $roof", it.bottom < roof) }
        labels.forEach { assertTrue("$case 超出画面：$it 不在 $stage 里", stage.contains(it)) }
    }

    /** 模拟车况在测试之间是同一份，空调现在可能开着 */
    private fun climate() = listOf(CLIMATE_ON, CLIMATE_OFF).first { find(it) != null }

    @Test
    fun calloutsControlTheCar() = control {
        val before = climate()
        val after = if (before == CLIMATE_ON) CLIMATE_OFF else CLIMATE_ON
        tap(before)
        advanceUntil { find(after) != null }
        assertTrue("点了「$before」没有变成「$after」", find(after) != null)
        tap(after)
        advanceUntil { find(before) != null }
        assertTrue("点了「$after」没有变成「$before」", find(before) != null)
    }

    /** 高风险的和按钮一样先确认，不能点一下就执行 */
    @Test
    fun openingTheTrunkStillAsks() = control {
        tap("后备箱, 打开")
        advance(800)
        assertTrue(screenReaderNodes(root).any { "确认" in it.label && "后备箱" in it.label })
        assertEquals(0f, scene.turned["trunk"])
    }

    @Test
    fun theControlCarTurnsWithTheFinger() = control {
        val yaw = scene.orbit.yaw
        val at = box(surface)
        val d = root.resources.displayMetrics.density
        val y = at.bottom / d - 60
        gesture(root, 260f, y, 160f, y, 200)
        advance(1500)
        assertFalse(scene.orbit.yaw == yaw)
    }

    private companion object {
        const val CLIMATE_ON = "空调 24°C, 关闭"
        const val CLIMATE_OFF = "空调, 打开"
    }
}
