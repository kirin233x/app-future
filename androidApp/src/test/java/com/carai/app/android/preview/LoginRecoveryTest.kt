package com.carai.app.android.preview

import android.content.Intent
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.domain.session.LogoutReason
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.ui.runtime.AppRuntime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric

/** 停在页面上时登录失效：给「去登录」，登录后自己重新加载 */
internal class LoginRecoveryTest : PageTest() {
    @Test
    fun reloadsAfterSigningInAgain() {
        prepare()
        val sessions = AppRuntime.graph.sessionManager
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, "addresses")).setup()
        val root = controller.get().window.decorView
        fun shown() = screenReaderNodes(root).map { it.label }
        // 页面打开了，第一个请求还没回来时登录失效
        sessions.logout(LogoutReason.UNAUTHORIZED)
        advanceUntil { "去登录" in shown() }
        assertTrue("${shown()}", "去登录" in shown())
        assertFalse("重新加载没有用，不该出现：${shown()}", "重新加载" in shown())

        sessions.login(Session("again", user = User("u1", "预览用户", "13800138000")))
        advanceUntil { shown().any { "13800000000" in it || "138****0000" in it } }
        assertFalse("登录后要自己重新加载：${shown()}", "去登录" in shown())
        assertTrue("${shown()}", shown().any { "138****0000" in it || "13800000000" in it })
        controller.pause().stop().destroy()
        advance(100)
    }
}
