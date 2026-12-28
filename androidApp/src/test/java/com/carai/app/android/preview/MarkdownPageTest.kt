package com.carai.app.android.preview

import android.content.Intent
import android.view.MotionEvent
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric

/** 公共 Markdown 组件在真实页面里的表现 */
internal class MarkdownPageTest : PageTest() {
    private fun demo(test: (root: android.view.View) -> Unit) {
        prepare()
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "component_demo").putExtra(PageStack.EXTRA_PARAMS, """{"id":"markdown"}""")).setup()
        val root = controller.get().window.decorView
        advance(1_600)
        test(root)
        controller.pause().stop().destroy()
        advance(100)
    }

    @Test
    fun longPressOffersCopy() = demo { root ->
        fun labels() = screenReaderNodes(root).map { it.label }
        val before = labels().count { it == "复制" }
        touch(root, MotionEvent.ACTION_DOWN, 100f, 255f)
        advanceUntil { labels().any { "全选" in it } }
        touch(root, MotionEvent.ACTION_UP, 100f, 255f)
        advance(400)
        assertTrue(labels().toString(), labels().any { "全选" in it })
        val cancel = position(root, labels().first { "取消" in it })
        gesture(root, cancel.first, cancel.second, cancel.first, cancel.second, 60)
        advance(400)
        assertEquals(before, labels().count { it == "复制" })
    }

    /** 代码整段复制，不带语言名和围栏 */
    @Test
    fun codeCanBeCopied() = demo { root ->
        val copy = position(root, "复制")
        gesture(root, copy.first, copy.second, copy.first, copy.second, 60)
        advance(300)
        val clip = root.context.getSystemService(android.content.ClipboardManager::class.java).primaryClip
        assertTrue("$clip", clip?.getItemAt(0)?.text?.startsWith("val report = ") == true)
    }

    /** 窄屏上表格横向滚动，页面本身不动 */
    @Test
    fun wideTableScrollsSideways() = demo { root ->
        val before = screenshot(root)
        gesture(root, 300f, 670f, 60f, 670f, 320)
        advance(600)
        val after = screenshot(root)
        fun same(from: Int, to: Int) = (from until to step 3).all { y -> (0 until before.width step 3).all { x -> before.getPixel(x, y) == after.getPixel(x, y) } }
        assertTrue("表格上面的内容不能动", same(400, 1000))
        assertTrue("表格应该滚动了", !same(1240, 1440))
    }

    @Test
    fun streamingEndsWithEverything() = demo { root ->
        gesture(root, 200f, 700f, 200f, 150f, 320)
        advance(500)
        val start = position(root, "开始")
        gesture(root, start.first, start.second, start.first, start.second, 60)
        advanceUntil { screenReaderNodes(root).any { it.label == "61.8 km" } }
        assertTrue(screenReaderNodes(root).any { it.label == "本周行程" })
    }
}
