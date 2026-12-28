package com.carai.app.android.preview

import android.content.Intent
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** 选照片和视频的页面，用真实的读相册代码 */
internal class MediaPickerPageTest : PageTest() {
    private fun open(params: String) = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "media_picker").putExtra(PageStack.EXTRA_PARAMS, params)).setup()

    @Test
    fun selectsInOrderAndStopsAtTheLimit() {
        prepare()
        val controller = open("""{"images":2,"videos":1,"total":3}""")
        val root = controller.get().window.decorView
        fun nodes() = screenReaderNodes(root).map { it.label }
        advanceUntil { "选择图片" in nodes() }
        assertTrue("${nodes()}", nodes().any { "完成（0/3）" in it })
        fun tapCell(column: Int, row: Int) {
            // 三列，选择圈在每格右上角
            val cell = root.width / root.resources.displayMetrics.density / 3
            val top = position(root, "选择图片").second - 22
            gesture(root, cell * (column + 1) - 16, top + cell * row + 16, cell * (column + 1) - 16, top + cell * row + 16, 60)
            advance(700)
        }
        // 最新的是 200、199、198、197（视频）
        tapCell(1, 0); tapCell(0, 0)
        assertTrue("${nodes()}", nodes().any { "完成（2/3）" in it })
        tapCell(2, 0)
        assertTrue("照片满了，不能再选：${nodes()}", nodes().any { "完成（2/3）" in it })
        tapCell(0, 1)
        assertTrue("视频另算：${nodes()}", nodes().any { "完成（3/3）" in it })
        controller.pause().stop().destroy()
        advance(500)
    }

    @Test
    fun explainsWhenThereIsNoAccessAndRecovers() {
        prepare(album = false)
        val controller = open("""{"images":9,"total":9}""")
        val app = controller.get().application
        val root = controller.get().window.decorView
        fun nodes() = screenReaderNodes(root).map { it.label }
        advanceUntil { shadowOf(controller.get()).lastRequestedPermission != null }
        controller.get().let { it.onRequestPermissionsResult(shadowOf(it).lastRequestedPermission.requestCode, emptyArray(), intArrayOf()) }
        advanceUntil { "去设置" in nodes() }
        assertTrue("${nodes()}", nodes().any { "看不到你的相册" in it })
        assertFalse("${nodes()}", nodes().any { "完成" in it })
        FakeAlbum.allow(app, all = false)
        val (x, y) = position(root, "去设置")
        gesture(root, x, y, x, y, 60)
        advance(300)
        controller.pause().resume()
        advanceUntil { nodes().any { "选择更多" in it } }
        assertTrue("${nodes()}", nodes().any { "完成（0/9）" in it })
        assertEquals("只允许一部分时给选择更多的入口", 1, nodes().count { "选择更多" in it })
        controller.pause().stop().destroy()
        advance(500)
    }
}
