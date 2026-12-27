package com.carai.app.android.preview

import android.content.Intent
import android.view.View
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.core.config.Experiments
import com.carai.app.core.storage.KvIds
import com.carai.app.domain.community.FeedChannel
import com.carai.app.domain.config.AppExperiments
import com.carai.app.ui.runtime.AppRuntime
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController

/** 社区推荐流正在看的时候换排版（单列 ↔ 双列）：接着看同一条，不回到最上面 */
internal class FeedPositionTest : PageTest() {
    private val graph get() = AppRuntime.graph
    private lateinit var controller: ActivityController<KuiklyRenderActivity>
    private val root: View get() = controller.get().window.decorView

    private fun open(layout: String) {
        prepare()
        show(layout)
        controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "home").putExtra(PageStack.EXTRA_PARAMS, """{"tab":"community"}""")).setup()
        advance(3_000)
    }

    @After
    fun close() {
        graph.remoteConfig.override(Experiments.forceKey(AppExperiments.COMMUNITY_LAYOUT).name, null)
        controller.pause().stop().destroy()
        advance(100)
    }

    private fun show(layout: String) = graph.remoteConfig.override(Experiments.forceKey(AppExperiments.COMMUNITY_LAYOUT).name, layout)

    private fun switchTo(layout: String) { show(layout); advance(1_500) }

    /** 单列时每条帖子都写着发布时间，返回屏幕上能看到的 */
    private fun times() = screenReaderNodes(root).map { it.label }.filter { it == "刚刚" || "昨天" in it || "前" in it || Regex("\\d\\d:\\d\\d") in it }

    /** 界面上最靠上的那条，页面自己记下来的位置；停在最上面时是 null */
    private fun top(channel: FeedChannel = FeedChannel.RECOMMEND): Int? {
        graph.core.restore.save()
        val values = JSONObject(graph.core.kv(KvIds.RECENT).getString("page_restore")!!).getJSONObject("values")
        return values.optString("community.${channel.id}").ifEmpty { null }?.let { JSONObject(it).getString("id").substringAfterLast('-').toInt() }
    }

    private fun scrollPast(index: Int) { repeat(40) { if ((top() ?: 0) < index) { gesture(root, 200f, 700f, 200f, 200f, 200); advance(900) } }; assertTrue("${top()}", top()!! >= index) }

    @Test
    fun gridToListAndBack() {
        open("grid")
        // 第二页里的
        scrollPast(24)
        val reading = top()
        show("list")
        val seen = List(10) { advance(FRAME); times() }
        assertTrue("要能认出帖子的时间：$seen", seen.last().isNotEmpty())
        assertTrue("中间不能闪一下最上面那条（刚刚发布的）：$seen", seen.none { "刚刚" in it })
        advance(1_500)
        assertEquals("双列换单列", reading, top())
        switchTo("grid")
        assertEquals("再换回双列", reading, top())
        gesture(root, 200f, 300f, 200f, 700f, 200); advance(1_500)
        assertTrue("换完以后还能正常滑动", top()!! < reading!!)
    }

    /** 正在滑的时候换排版：接着看手指停下时的那条，不是上一次停下的 */
    @Test
    fun switchingWhileScrollingUsesTheCurrentPost() {
        open("grid")
        scrollPast(8)
        val before = top()!!
        gesture(root, 200f, 700f, 200f, 100f, 200, release = false)
        assertEquals("还没停下，没有记", before, top())
        switchTo("list")
        assertTrue("$before → ${top()}", top()!! > before)
    }

    /** 各个频道各记各的 */
    @Test
    fun channelsKeepTheirOwnPlace() {
        open("grid")
        scrollPast(8)
        val recommend = top()
        gesture(root, 330f, 400f, 60f, 400f, 150); advance(1_000)
        gesture(root, 330f, 400f, 60f, 400f, 150); advance(3_000)
        repeat(2) { gesture(root, 200f, 700f, 200f, 200f, 200); advance(900) }
        advance(3_000)
        val news = top(FeedChannel.NEWS)
        assertTrue("$news", news != null && news != recommend)
        switchTo("list")
        assertEquals(news, top(FeedChannel.NEWS))
        assertEquals(recommend, top())
    }
}
