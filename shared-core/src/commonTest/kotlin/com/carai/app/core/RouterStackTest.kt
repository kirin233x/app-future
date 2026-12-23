package com.carai.app.core

import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.LaunchMode
import com.carai.app.core.router.LinkSource
import com.carai.app.core.router.NavCommand
import com.carai.app.core.router.NativePages
import com.carai.app.core.router.RecordingNavigator
import com.carai.app.core.router.RouteDecision
import com.carai.app.core.router.RouteEntry
import com.carai.app.core.router.RouteMeta
import com.carai.app.core.router.RouteParams
import com.carai.app.core.router.RouteRequest
import com.carai.app.core.router.RouteRequirement
import com.carai.app.core.router.RouteTransition
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 页面栈：push / replace / backTo / toMain、结果返回、去重、冷启动链接 */
class RouterStackTest {
    private object Login : RouteRequirement

    private var time = 1_000_000L
    private val clock = object : AppClock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(time)
    }
    private var loggedIn = false
    private val nav = RecordingNavigator()
    private val router = AppRouter(nav, clock).apply {
        register(
            RouteMeta("home", exported = true), RouteMeta("a", exported = true), RouteMeta("b"), RouteMeta("c"),
            RouteMeta("login", launchMode = LaunchMode.SINGLE_TOP, transition = RouteTransition.BOTTOM),
            RouteMeta("secret", requires = setOf(Login), exported = true, links = listOf("/secret/:id")),
            RouteMeta("missing"),
        )
        requirements.rule<Login> { if (loggedIn) null else RouteRequest("login") }
    }

    private fun attach() = nav.attach(router)
    private fun pages() = nav.host.entries.map { it.page }
    /** 隔开时间，避免被当成连点 */
    private fun push(page: String, params: Map<String, Any?> = emptyMap()) = router.push(page, params).also { time += 1000 }
    private fun back(result: Any? = null) { router.back(result); time += 1000 }

    @Test
    fun pushReplaceAndBack() {
        attach()
        push("a"); push("b")
        assertEquals(listOf("home", "a", "b"), pages())
        assertTrue(router.stack.canGoBack)
        router.replace("c"); time += 1000
        assertEquals(listOf("home", "a", "c"), pages())
        back(); back()
        assertEquals(listOf("home"), pages())
        assertFalse(router.stack.canGoBack)
        val sent = nav.commands.size
        back()
        assertEquals(sent, nav.commands.size, "主页上返回不发指令，不会退出 App")
        router.replace("a")
        assertEquals(listOf("home", "a"), pages(), "替换主页等于打开：栈底始终是主页")
    }

    @Test
    fun backToDelta() {
        attach()
        listOf("a", "b", "c").forEach { push(it) }
        router.backTo(0); router.backTo(-1)
        assertEquals(4, pages().size)
        router.backTo(2)
        assertEquals(listOf("home", "a"), pages())
        push("b")
        router.backTo(99)
        assertEquals(listOf("home"), pages())
        // 一条指令完成，不逐页退
        assertEquals(5, nav.commands.size - 1)
    }

    @Test
    fun backToPagePicksNearestBelowCurrent() {
        attach()
        push("a", mapOf("n" to 1)); push("a", mapOf("n" to 2)); push("b")
        assertTrue(router.backTo("a"))
        assertEquals("2", router.stack.top?.params?.get("n").toString())
        assertTrue(router.backTo("a"))
        assertEquals("1", router.stack.top?.params?.get("n").toString())
        assertTrue(router.backTo("a"), "已经在该页")
        assertFalse(router.backTo("c"))
        assertEquals(listOf("home", "a"), pages())
    }

    @Test
    fun toMainPopsAndSelectsTab() {
        attach()
        push("a"); push("b")
        assertTrue(router.toMain("me"))
        assertEquals(listOf("home"), pages())
        assertEquals("me", router.mainTab.value)
        router.consumeMainTab()
        // 打开主页等于回主页，不会出现两个主页
        push("a"); push("home", mapOf("tab" to "mall"))
        assertEquals(listOf("home"), pages())
        assertEquals("mall", router.mainTab.value)
    }

    @Test
    fun toMainCreatesHomeWhenAbsent() {
        nav.attach(router, listOf(RouteEntry("x", "a")))
        push("b")
        router.backTo(9)
        assertEquals(listOf("home"), pages())
        assertTrue(nav.commands.last() is NavCommand.Main)
    }

    @Test
    fun toMainRespectsRequirementsAndInterceptors() {
        attach()
        push("a")
        var block = true
        router.addInterceptor { r, _ -> if (r.page == "home" && block) RouteDecision.Reject("busy") else RouteDecision.Proceed }
        assertFalse(router.toMain())
        assertEquals(listOf("home", "a"), pages())
        block = false
        router.register(RouteMeta("home", requires = setOf(Login)))
        assertTrue(router.toMain("me"))
        assertEquals(listOf("home", "a", "login"), pages())
        loggedIn = true; time += 1000
        finishTop()
        assertEquals(listOf("home"), pages())
        assertEquals("me", router.mainTab.value)
    }

    @Test
    fun repeatedTapsOpenOnce() {
        attach()
        router.push("a", mapOf("id" to 1)); router.push("a", mapOf("id" to "1"))
        assertEquals(listOf("home", "a"), pages())
        router.push("a", mapOf("id" to 2))
        assertEquals(3, pages().size, "参数不同不算重复")
        time += 1000
        router.push("a", mapOf("id" to 2))
        assertEquals(4, pages().size, "standard：过了连点窗口可以再开")
        push("login"); push("login")
        assertEquals(1, pages().count { it == "login" }, "singleTop")
        router.back(); router.back()
        assertEquals(4, pages().size, "连点返回只退一页")
    }

    @Test
    fun reopenRightAfterClosing() {
        attach()
        router.push("a"); nav.userBack(); router.push("a")
        assertEquals(listOf("home", "a"), pages())
    }

    @Test
    fun resultIsDeliveredAfterPageCloses() = runTest {
        attach()
        val picked = async(start = CoroutineStart.UNDISPATCHED) { router.pushForResult("a") }
        assertFalse(picked.isCompleted)
        back("beijing")
        assertEquals("beijing", picked.await())
    }

    @Test
    fun closingWithoutResultCancels() = runTest {
        attach()
        val gesture = async(start = CoroutineStart.UNDISPATCHED) { router.pushForResult("a") }
        nav.userBack()
        assertNull(gesture.await())
        val cleared = async(start = CoroutineStart.UNDISPATCHED) { router.pushForResult("a") }
        push("b")
        assertFalse(cleared.isCompleted, "上面又开了一页，仍在等")
        router.toMain()
        assertNull(cleared.await())
        router.addInterceptor { r, _ -> if (r.page == "b") RouteDecision.Reject("no") else RouteDecision.Proceed }
        assertNull(router.pushForResult("b"))
        assertNull(router.pushForResult(NativePages.APP_SETTINGS), "不占栈的页面立即返回")
    }

    @Test
    fun resultSurvivesLoginRedirect() = runTest {
        attach()
        val r = async(start = CoroutineStart.UNDISPATCHED) { router.pushForResult("secret", mapOf("id" to 7), RouteTransition.FADE) }
        assertEquals(listOf("home", "login"), pages())
        assertEquals(RouteTransition.BOTTOM, nav.opened.last().transition)
        loggedIn = true; time += 1000
        finishTop()
        assertEquals(listOf("home", "secret"), pages())
        assertEquals(RouteTransition.FADE, nav.opened.last().transition, "指定的转场跟着目标页")
        assertFalse(r.isCompleted)
        back(42)
        assertEquals(42, r.await())
    }

    @Test
    fun callerCanCloseItselfRightAfterResult() = runTest {
        attach()
        push("b")
        val chain = async(start = CoroutineStart.UNDISPATCHED) { router.pushForResult("a").also { router.back(it) } }
        router.back("x")
        assertEquals("x", chain.await())
        assertEquals(listOf("home"), pages())
    }

    @Test
    fun hostStackWinsAndPendingCommandsReplay() {
        // 不 attach：指令发出去还没回报
        router.onHostStack(0, listOf(RouteEntry("root", "home")))
        router.push("a")
        router.push("b")
        assertEquals(listOf("home", "a", "b"), router.stack.entries.map { it.page })
        val first = nav.commands.first() as NavCommand.Push
        router.onHostStack(first.seq, listOf(RouteEntry("root", "home"), first.entry))
        assertEquals(listOf("home", "a", "b"), router.stack.entries.map { it.page })
        // 用户在 b 打开前侧滑关掉了 a
        router.onHostStack(first.seq, listOf(RouteEntry("root", "home")))
        assertEquals(listOf("home", "b"), router.stack.entries.map { it.page })
    }

    @Test
    fun staleBackIsIgnoredByHost() {
        attach()
        push("a"); push("b")
        val top = nav.host.top!!
        nav.userBack()
        nav.navigate(NavCommand.Back(99, 1, top.id))
        assertEquals(listOf("home", "a"), pages())
    }

    @Test
    fun unknownPagesFallBack() {
        attach()
        router.register(RouteMeta("not_found"))
        router.notFoundPage = "not_found"
        router.pageExists = { it != "missing" }
        push("typo")
        assertEquals("not_found" to "typo", nav.opened.last().let { it.page to it.params["page"] })
        push("missing")
        assertEquals("missing", nav.opened.last().params["page"])
        push(NativePages.NATIVE_DEMO)
        assertEquals(NativePages.NATIVE_DEMO, nav.opened.last().page)
    }

    @Test
    fun externalLinksWaitForHomeAndRespectExported() {
        router.links.hosts = setOf("app.example.com")
        router.register(RouteMeta("not_found"))
        router.notFoundPage = "not_found"
        val opened = mutableListOf<String>()
        router.onLinkOpened = { opened += "${it.source.id}:${it.page}" }
        loggedIn = true
        // 冷启动：主页还没有
        assertTrue(router.openUrl("https://app.example.com/secret/9?_source=x&redirect=b", LinkSource.PUSH))
        assertTrue(nav.commands.isEmpty())
        attach()
        assertEquals(listOf("home", "secret"), pages())
        val req = nav.opened.single()
        assertEquals(mapOf<String, Any?>("id" to "9", RouteParams.SOURCE to "push"), req.params)
        assertEquals(RouteTransition.NONE, req.transition)
        time += 1000
        // 内部页面不能从外部打开，但 App 自己可以
        router.openUrl("carai://b", LinkSource.SYSTEM); time += 1000
        assertEquals("not_found", pages().last())
        router.openUrl("carai://b"); time += 1000
        assertEquals("b", pages().last())
        assertEquals(listOf("push:secret", "link:null"), opened)
        // 没有对应页面的 https：内部交给浏览器，外部进降级页
        assertFalse(router.openUrl("https://app.example.com/activity/1"))
        assertFalse(router.openUrl("https://other.com/secret/1", LinkSource.H5))
        val n = nav.commands.size
        assertTrue(router.openUrl("carai://", LinkSource.SYSTEM))
        assertEquals(n, nav.commands.size, "只唤起，不改变页面")
    }

    @Test
    fun externalLinkGoesThroughGuards() {
        attach()
        router.openUrl("carai://secret?id=3", LinkSource.SCAN)
        assertEquals("login", pages().last())
        loggedIn = true; time += 1000
        finishTop()
        assertEquals(listOf("home", "secret"), pages())
        assertEquals("scan", nav.opened.last().params[RouteParams.SOURCE].toString())
    }

    private fun finishTop() {
        val p = router.stack.top!!.params
        router.finishAndResume { p[it]?.toString() }
    }
}
