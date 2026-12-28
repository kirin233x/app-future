package com.carai.app.android.preview

import android.content.Intent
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

/** 3D 车模演示页，从共享页面一直走到 Android 原生视图，只有渲染是假的 */
internal class CarModelPageTest : PageTest() {
    private val original = KRScene3DView.createRenderer
    private lateinit var scene: FakeSceneRenderer
    private lateinit var root: View

    @After
    fun restore() { KRScene3DView.createRenderer = original }

    private fun nodes() = screenReaderNodes(root).map { it.label }

    private fun descriptions(v: View = root): List<String> =
        listOfNotNull(v.contentDescription?.toString()) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { descriptions(g.getChildAt(it)) } } ?: emptyList())

    private fun tap(label: String) {
        val (x, y) = position(root, label)
        gesture(root, x, y, x, y, 60)
        advance(300)
    }

    private fun open(done: () -> Unit) {
        prepare()
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "demo_car_model")).setup()
        root = controller.get().window.decorView
        done()
        controller.pause().stop().destroy()
        advance(300)
    }

    private fun openWithScene(done: () -> Unit) {
        KRScene3DView.createRenderer = { surface, _ -> FakeSceneRenderer(surface).also { scene = it } }
        open { advanceUntil { "左车门, 打开" in descriptions() }; advance(700); done() }
        assertTrue(scene.destroyed)
    }

    @Test
    fun labelOpensAndClosesTheDoor() = openWithScene {
        assertEquals(0f, scene.turned["door_l"])
        assertFalse("另一侧的车门看不到，不显示标签：${nodes()}", "右车门, 打开" in descriptions())
        tap("左车门, 打开")
        advanceUntil { "左车门开着, 关闭" in descriptions() }
        assertEquals(-62f, scene.turned["door_l"])
        // 车门还在转的时候标签是藏起来的，等它停下
        advance(800)
        tap("左车门开着, 关闭")
        advanceUntil { "左车门, 打开" in descriptions() }
        assertEquals(0f, scene.turned["door_l"])
    }

    @Test
    fun openingADoorKeepsTheAngleTheUserTurnedTo() = openWithScene {
        val yaw = scene.orbit.yaw
        gesture(root, 200f, 200f, 260f, 200f, 200)
        advance(1500)
        val turned = scene.orbit.yaw
        assertTrue("$yaw → $turned", turned < yaw - 10)
        tap("引擎盖, 打开")
        advanceUntil { "引擎盖开着, 关闭" in descriptions() }
        advance(800)
        assertEquals(turned, scene.orbit.yaw, 0.01f)
    }

    @Test
    fun draggedPictureLandsOnThePanelUnderTheFinger() = openWithScene {
        tap("涂装")
        advanceUntil { "贴闪电" in descriptions() }
        val before = scene.textures.size
        scene.hit = "paint_hood"
        val (x, y) = position(root, "贴闪电")
        gesture(root, x, y, x + 20, 260f, 300)
        advanceUntil { scene.textures.size > before }
        advance(300)
        assertTrue("贴上后选中这张图：${nodes()}", nodes().any { "删除这张图片" in it })
        // 拖到车窗上不贴
        scene.hit = "body_glass"
        val count = scene.textures.size
        gesture(root, x, y, x + 20, 260f, 300)
        advance(500)
        assertEquals(count, scene.textures.size)
        tap("撤销")
        assertFalse("${nodes()}", nodes().any { "删除这张图片" in it })
    }

    @Test
    fun sceneSwitchChangesTheSky() = openWithScene {
        assertEquals("skybox", scene.backdrop)
        tap("场景")
        tap("透明")
        advanceUntil { scene.backdrop == "transparent" }
        val loaded = scene.environments
        tap("夜景")
        advanceUntil { scene.environments > loaded }
        assertEquals("skybox", scene.backdrop)
    }

    @Test
    fun nothingIsDrawnWhileNothingMoves() = openWithScene {
        advance(1500)
        val frames = scene.frames
        advance(1000)
        assertEquals(frames, scene.frames)
    }

    @Test
    fun showsPictureWhen3dIsUnavailable() = open {
        // JVM 上加载不了 Filament 的 so，正好是设备不支持时的情形
        advanceUntil { nodes().any { "显示不了" in it } }
        assertTrue("${nodes()}", nodes().any { "这台设备暂时显示不了 3D 车模" in it })
    }
}
