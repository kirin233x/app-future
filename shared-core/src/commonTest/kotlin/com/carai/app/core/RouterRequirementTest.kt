package com.carai.app.core

import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.NavCommand
import com.carai.app.core.router.RecordingNavigator
import com.carai.app.core.router.RouteDecision
import com.carai.app.core.router.RouteMeta
import com.carai.app.core.router.RouteParams
import com.carai.app.core.router.RouteRequest
import com.carai.app.core.router.RouteRequirement
import com.carai.app.core.router.RouteRejection
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouterRequirementTest {
    private object Login : RouteRequirement
    private data class Agree(val id: String) : RouteRequirement
    private object Unknown : RouteRequirement

    private val nav = RecordingNavigator()
    private var loggedIn = false
    private val agreed = mutableSetOf<String>()
    private val router = AppRouter(nav).apply {
        register(
            RouteMeta("login"),
            RouteMeta("agreement", skipGlobalRequirements = true),
            RouteMeta("control", "控车", setOf(Agree("control"), Login)),
            RouteMeta("broken", "", setOf(Unknown)),
        )
        requirements.rule<Login> { if (loggedIn) null else RouteRequest("login") }
        requirements.rule<Agree> { if (it.id in agreed) null else RouteRequest("agreement", mapOf("id" to it.id)) }
        requirements.requireGlobally(Agree("privacy"))
    }

    /** 模拟当前页（最后打开的页面）完成后继续 */
    private fun finishCurrent() {
        val params = nav.opened.last().params
        router.finishAndResume { params[it]?.toString() }
    }

    @Test
    fun requirementsAreSatisfiedOneByOneThenResume() {
        router.push("control", mapOf("tab" to 2))
        // 全局条件最先
        assertEquals("agreement" to "privacy", nav.opened.last().let { it.page to it.params["id"] })
        assertTrue(nav.commands.last() is NavCommand.Push)
        agreed += "privacy"
        finishCurrent()
        // 页面条件按规则登记顺序（Login 在前），而不是 RouteMeta 的书写顺序；替换当前页
        assertEquals("login", nav.opened.last().page)
        assertTrue(nav.commands.last() is NavCommand.Replace)
        loggedIn = true
        finishCurrent()
        assertEquals("control", nav.opened.last().params["id"])
        agreed += "control"
        finishCurrent()
        assertEquals("control", nav.opened.last().page)
        assertEquals(2, nav.opened.last().params["tab"].toString().toInt())
        assertEquals(0, nav.backCount)
    }

    @Test
    fun finishWithoutTargetGoesBack() {
        router.finishAndResume { "" }
        assertEquals(1, nav.backCount)
        assertTrue(nav.opened.isEmpty())
    }

    @Test
    fun ensureChecksActions() {
        agreed += "privacy"
        assertFalse(router.ensure(Login))
        assertEquals("login", nav.opened.last().page)
        assertNull(nav.opened.last().params[RouteParams.REDIRECT])
        loggedIn = true
        assertTrue(router.ensure(Login))
        assertEquals(1, nav.opened.size)
    }

    @Test
    fun missingRuleFailsClosedAndInterceptorsRunFirstByOrder() = runTest {
        val rejected = mutableListOf<RouteRejection>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { router.rejections.collect { rejected += it } }
        agreed += "privacy"
        assertFalse(router.push("broken"))
        // 页面下线：不会先要求登录
        val trace = mutableListOf<String>()
        router.addInterceptor(order = 10) { r, _ -> trace += "b"; if (r.page == "control") RouteDecision.Reject("offline", "功能维护中") else RouteDecision.Proceed }
        router.addInterceptor(order = 1) { _, _ -> trace += "a"; RouteDecision.Proceed }
        assertFalse(router.push("control"))
        assertEquals(listOf("a", "b"), trace)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf<String?>("页面暂不可用", "功能维护中"), rejected.map { it.userMessage })
        assertTrue(nav.opened.isEmpty())
        job.cancel()
    }
}
