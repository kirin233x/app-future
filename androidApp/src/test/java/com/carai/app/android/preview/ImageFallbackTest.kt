package com.carai.app.android.preview

import android.content.Intent
import android.view.View
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Robolectric

/** 图片坏了或没有时显示默认内容，换成好的图后默认内容要消失（车型图切车时就是这样换的） */
internal class ImageFallbackTest : PageTest() {
    @Test
    fun brokenAndMissingImagesShowTheDefault() {
        prepare()
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "component_demo").putExtra(PageStack.EXTRA_PARAMS, """{"id":"image"}""")).setup()
        val root = controller.get().window.decorView
        advance(1_600)
        gesture(root, 200f, 700f, 200f, 300f, 320)
        advance(1_200)
        assertEquals("正常", 0, defaults(root))
        listOf("损坏" to 1, "没有图" to 1, "正常" to 0, "损坏" to 1).forEach { (chip, shown) ->
            val (x, y) = position(root, chip)
            gesture(root, x, y, x, y, 60)
            advance(1_200)
            assertEquals(chip, shown, defaults(root))
        }
        controller.pause().stop().destroy()
        advance(100)
    }

    private fun defaults(root: View) = screenReaderNodes(root).count { it.label == "默认内容" }
}
