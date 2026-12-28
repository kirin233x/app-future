package com.carai.app.android.preview

import android.content.Intent
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.core.storage.KvIds
import com.carai.app.domain.AppBadges
import com.carai.app.ui.router.Pages
import com.carai.app.ui.runtime.AppRuntime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** 主页底部的助手圆钮和左上角的头像 */
internal class HomeBarTest : PageTest() {
    private fun opened(): String? = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity?.getStringExtra(PageStack.EXTRA_PAGE)

    @Test
    fun assistantAndAvatarOpenPagesWithoutSwitchingTabs() {
        prepare()
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, Pages.HOME).putExtra(PageStack.EXTRA_PARAMS, """{"tab":"service"}""")).setup()
        val root = controller.get().window.decorView
        fun selected() = screenReaderNodes(root).filter { it.label.contains("已选中") }.map { it.label }
        fun tap(match: (String) -> Boolean) {
            val label = screenReaderNodes(root).first { it.clickable && match(it.label) }.label
            val (x, y) = position(root, label)
            gesture(root, x, y, x, y, 60)
            advance(500)
        }
        advanceUntil { selected().isNotEmpty() }
        advance(500)
        val tab = selected()
        assertTrue("$tab", tab.single().contains("服务"))
        opened()

        // 服务页里的入口叫「AI 助手」
        tap { it.startsWith("助手") }
        assertEquals(Pages.ASSISTANT, opened())
        assertEquals("圆钮不是 Tab", tab, selected())

        tap { it.startsWith("我的,") }
        assertEquals(Pages.ME, opened())
        assertEquals(tab, selected())
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 助手的红点只在圆钮上，头像不跟着亮 */
    @Test
    fun assistantBadgeIsNotCountedOnTheAvatar() = runBlocking<Unit> {
        prepare()
        val badges = AppRuntime.graph.badges
        AppRuntime.graph.core.kv(KvIds.RECENT).putString("seen.u1", "{}")
        assertTrue(badges.of(AppBadges.ASSISTANT).first().dot)
        assertEquals(false, badges.of(AppBadges.ME).first().dot)
    }
}
