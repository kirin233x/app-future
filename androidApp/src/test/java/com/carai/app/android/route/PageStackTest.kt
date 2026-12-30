package com.carai.app.android.route

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import com.carai.app.android.DeepLinkActivity
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.MainActivity
import com.carai.app.android.NativeDemoActivity
import com.carai.app.android.R
import com.carai.app.android.host.PageStack
import com.carai.app.android.preview.ShadowMMKV
import com.carai.app.core.router.LinkSource
import com.carai.app.core.router.RouteTransition
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.ui.router.Pages
import com.carai.app.ui.runtime.AppRuntime
import com.tencent.kuikly.core.render.android.css.ktx.toMap
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * 用真实的共享层路由 + 真实 Activity 验证页面栈。Robolectric 不会自动创建 startActivity 的目标，
 * 由 [settle] 扮演系统：创建新 Activity、销毁已 finish 的、恢复栈顶。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [ShadowMMKV::class], instrumentedPackages = ["com.tencent.mmkv"])
class PageStackTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val router get() = AppRuntime.graph.core.router
    private val task = ArrayList<ActivityController<out Activity>>()
    /** 每个页面被恢复到前台的次数：用来证明中间页没有闪过 */
    private val resumed = ArrayList<String>()

    @Before
    fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val g = AppRuntime.graph
        g.sessionManager.login(Session("t", user = User("u1", "测试", "13800138000")))
        Agreements.all.forEach { g.agreements.accept(it) }
    }

    @After
    fun tearDown() {
        task.asReversed().toList().forEach { it.get().finish(); it.pause().stop().destroy() }
        task.clear()
        idle()
        assertEquals(emptyList<String>(), PageStack.pages)
    }

    private fun idle(ms: Long = 48) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); Thread.sleep(5) }

    private fun settle() {
        repeat(4) {
            idle()
            while (true) {
                val intent = shadowOf(app).nextStartedActivity ?: break
                create(intent, null)
            }
            if (task.any { it.get().isFinishing }) {
                val wasTop = task.last().get().isFinishing
                task.filter { it.get().isFinishing }.forEach { c ->
                    if (c === task.last()) c.pause()
                    c.stop().destroy()
                }
                task.removeAll { it.get().isFinishing }
                if (wasTop) task.lastOrNull()?.let { it.restart().start().resume().visible(); resumed += name(it.get()) }
            }
        }
        // 超过连点保护窗口
        Thread.sleep(420)
    }

    private fun create(intent: Intent, state: Bundle?) {
        val type = Class.forName(intent.component?.className ?: MainActivity::class.java.name).asSubclass(Activity::class.java)
        val c = Robolectric.buildActivity(type, intent)
        if (type != DeepLinkActivity::class.java) task.lastOrNull()?.let { if (!it.get().isFinishing) it.pause().stop() }
        c.create(state)
        if (type == DeepLinkActivity::class.java) { assertTrue(c.get().isFinishing); c.destroy(); return }
        c.start().resume().visible()
        task += c
        resumed += name(c.get())
    }

    private fun name(a: Activity) = (a as com.carai.app.android.host.RouteActivity).pageName
    private fun launch() { create(Intent(app, MainActivity::class.java), null); settle() }
    private fun push(vararg pages: String) = pages.forEach { assertTrue(router.push(it)); settle() }
    /** 主页要先重组才会打开「我的」，快慢看机器：等到为止，最多 5 秒，之后的断言不变 */
    private fun settleUntil(done: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000
        do settle() while (!done() && System.nanoTime() < deadline)
    }

    /** 三方一致：宿主栈、真实 Activity、共享层镜像 */
    private fun assertStack(vararg pages: String) {
        assertEquals(pages.toList(), PageStack.pages)
        assertEquals(pages.toList(), task.map { name(it.get()) })
        assertEquals(pages.toList(), router.stack.entries.map { it.page })
    }

    @Test
    fun pushBackToAndMain() {
        launch()
        push(Pages.SETTINGS, Pages.TOOLBOX, Pages.DEBUG, Pages.NATIVE_PROFILE)
        assertTrue(task.last().get() is NativeDemoActivity)
        assertStack(Pages.HOME, Pages.SETTINGS, Pages.TOOLBOX, Pages.DEBUG, Pages.NATIVE_PROFILE)
        resumed.clear()
        router.backTo(2); settle()
        assertStack(Pages.HOME, Pages.SETTINGS, Pages.TOOLBOX)
        assertEquals("中间页不能被恢复到前台", listOf(Pages.TOOLBOX), resumed)
        push(Pages.DEMO_STORAGE, Pages.DEBUG)
        assertTrue(router.backTo(Pages.SETTINGS)); settle()
        assertStack(Pages.HOME, Pages.SETTINGS)
        push(Pages.TOOLBOX)
        val home = task.first().get()
        resumed.clear()
        assertTrue(router.toMain("service")); settle()
        assertStack(Pages.HOME)
        assertEquals(listOf(Pages.HOME), resumed)
        assertTrue("主页没有重建", home === task.single().get())
    }

    /** 「我的」以前是主页的一个 Tab，推送和网页里的旧链接还在用 */
    @Test
    fun oldMeTabLinksOpenTheMePage() {
        launch(); push(Pages.SETTINGS)
        assertTrue(router.openUrl("carai://home?tab=me")); settleUntil { PageStack.pages.last() == Pages.ME }
        assertStack(Pages.HOME, Pages.ME)
        router.back(); settle()
        assertStack(Pages.HOME)
        assertTrue(router.toMain("me")); settleUntil { PageStack.pages.last() == Pages.ME }
        assertStack(Pages.HOME, Pages.ME)
    }

    /** 车辆控制页并入了爱车页，桌面快捷方式和推送里的旧链接还在用 */
    @Test
    fun oldControlLinksOpenTheCarTab() {
        launch(); push(Pages.SETTINGS)
        assertTrue(router.openUrl("carai://vehicle_control", LinkSource.PUSH)); settle()
        assertStack(Pages.HOME)
    }

    /** 外部能直接打开：每款车、全部车型、整车订单 */
    @Test
    fun carSaleLinksOpenTheirPages() {
        launch()
        fun open(url: String, page: String, vararg params: Pair<String, String>) {
            assertTrue(url, router.openUrl(url, LinkSource.SYSTEM)); settle()
            assertStack(Pages.HOME, page)
            params.forEach { (k, v) -> assertEquals(url, v, router.stack.top?.params?.get(k)) }
            router.toMain(); settle()
        }
        open("carai://car_model?id=X7", Pages.CAR_MODEL, "id" to "X7")
        open("carai://models/X7", Pages.CAR_MODEL, "id" to "X7")
        open("https://app.example.com/models/X7?from=wechat", Pages.CAR_MODEL, "id" to "X7")
        open("https://app.example.com/models", Pages.CAR_MODEL)
        open("carai://car_model?category=SUV", Pages.CAR_MODEL, "category" to "SUV")
        // 之前发出去的链接
        open("carai://car_models?category=SUV", Pages.CAR_MODEL, "category" to "SUV")
        open("https://app.example.com/models/X7/config", Pages.CAR_CONFIG, "model" to "X7")
        open("carai://car_order?id=CO20261201", Pages.CAR_ORDER, "id" to "CO20261201")
        open("https://app.example.com/car-orders/CO20261201", Pages.CAR_ORDER, "id" to "CO20261201")
        open("https://app.example.com/car-orders", Pages.CAR_ORDER)
        // 车库是 App 里面选车用的，不对外
        open("carai://car_bays", Pages.NOT_FOUND)
    }

    /** 车型不用登录；订单先登录，登录后接着打开 */
    @Test
    fun carOrderLinkResumesAfterLogin() {
        AppRuntime.graph.sessionManager.logout()
        launch()
        assertTrue(router.openUrl("carai://car_model?id=X7", LinkSource.SYSTEM)); settle()
        assertStack(Pages.HOME, Pages.CAR_MODEL)
        assertTrue(router.openUrl("carai://car_order?id=CO20261201", LinkSource.SYSTEM)); settle()
        assertStack(Pages.HOME, Pages.CAR_MODEL, Pages.LOGIN)
        val login = checkNotNull(router.stack.top).params
        AppRuntime.graph.sessionManager.login(Session("t", user = User("u1", "测试", "13800138000")))
        router.finishAndResume { login[it]?.toString() }; settle()
        assertStack(Pages.HOME, Pages.CAR_MODEL, Pages.CAR_ORDER)
        assertEquals("CO20261201", router.stack.top?.params?.get("id"))
    }

    @Test
    fun replaceClosesOldPage() {
        launch(); push(Pages.SETTINGS)
        val old = task.last().get()
        assertTrue(router.replace(Pages.TOOLBOX, transition = RouteTransition.FADE)); settle()
        assertStack(Pages.HOME, Pages.TOOLBOX)
        assertTrue(old.isDestroyed)
    }

    @Test
    fun systemBackKeyCancelsResult() {
        launch()
        var result: Any? = "pending"
        AppRuntime.scope.launch { result = router.pushForResult(Pages.SETTINGS) }
        settle()
        assertEquals("pending", result)
        val top = task.last().get()
        top.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        top.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        settle()
        assertStack(Pages.HOME)
        assertNull(result)
        AppRuntime.scope.launch { result = router.pushForResult(Pages.NATIVE_PROFILE) }
        settle()
        router.back("ok"); settle()
        assertEquals("ok", result)
    }

    @Test
    fun transitionsAreReversedOnClose() {
        launch()
        router.push(Pages.SETTINGS, transition = RouteTransition.BOTTOM); settle()
        val page = task.last().get()
        assertEquals(R.anim.route_bottom_enter, shadowOf(task.first().get()).pendingTransitionEnterAnimationResourceId)
        router.back(); idle()
        assertEquals(R.anim.route_bottom_exit, shadowOf(page).pendingTransitionExitAnimationResourceId)
        settle()
    }

    /** 开发者选项「不保留活动」/ 内存不足：下面的页面被回收，退栈时不能漏掉它们 */
    @Test
    fun reclaimedPagesAreStillPopped() {
        launch(); push(Pages.SETTINGS, Pages.TOOLBOX, Pages.DEBUG)
        val reclaimed = task[1]
        val state = Bundle()
        reclaimed.saveInstanceState(state).destroy()
        assertStackPages(Pages.HOME, Pages.SETTINGS, Pages.TOOLBOX, Pages.DEBUG)
        router.toMain(); idle()
        assertStackPages(Pages.HOME)
        // 系统要显示它时会重建：应该立即关闭
        val again = Robolectric.buildActivity(KuiklyRenderActivity::class.java, reclaimed.get().intent).create(state)
        assertTrue(again.get().isFinishing)
        again.destroy()
        task.removeAt(1)
        settle()
        assertStack(Pages.HOME)
    }

    /** 进程被系统杀掉后从最近任务恢复：系统只重建栈顶，下面的页面要靠保存的记录还原 */
    @Test
    fun stackIsRestoredAfterProcessDeath() {
        launch(); push(Pages.SETTINGS, Pages.TOOLBOX)
        val state = Bundle()
        val top = task.last()
        top.saveInstanceState(state)
        val intents = task.map { it.get().intent }
        task.asReversed().toList().forEach { it.pause().stop().destroy() }
        task.clear()
        // 新进程里静态状态是空的
        (PageStack::class.java.getDeclaredField("entries").apply { isAccessible = true }.get(PageStack) as MutableList<*>).clear()
        create(intents.last(), state); idle()
        assertStackPages(Pages.HOME, Pages.SETTINGS, Pages.TOOLBOX)
        assertEquals(3, router.stack.size)
        assertTrue(router.backTo(Pages.SETTINGS)); idle()
        assertStackPages(Pages.HOME, Pages.SETTINGS)
        assertTrue(task.last().get().isFinishing)
        task.last().pause().stop().destroy(); task.clear()
        intents.take(2).forEach { create(it, null) }
        settle()
        assertStack(Pages.HOME, Pages.SETTINGS)
    }

    private fun assertStackPages(vararg pages: String) = assertEquals(pages.toList(), PageStack.pages)

    @Test
    fun coldStartLinkKeepsHomeAtBottom() {
        assertFalse(router.stack.hasPage(Pages.HOME))
        startActivity(link("https://app.example.com/post/p1?utm=1"))
        assertStack(Pages.HOME, Pages.POST_DETAIL)
        assertEquals("p1", (task.last().get() as KuiklyRenderActivity).pageParams.toMap()["id"])
        router.back(); settle()
        assertStack(Pages.HOME)
    }

    @Test
    fun hotLinkOpensOnTopAndGuardsApply() {
        launch(); push(Pages.SETTINGS)
        startActivity(link("carai://post_detail?id=9"))
        assertStack(Pages.HOME, Pages.SETTINGS, Pages.POST_DETAIL)
        startActivity(link("carai://debug"))
        assertStack(Pages.HOME, Pages.SETTINGS, Pages.POST_DETAIL, Pages.NOT_FOUND)
        AppRuntime.graph.logout(); idle()
        startActivity(link("carai://booking?type=test_drive"))
        assertEquals(Pages.LOGIN, PageStack.pages.last())
    }

    @Test
    fun coldStartBeforePrivacyAccepted() {
        AppRuntime.graph.agreements.revoke(Agreements.PRIVACY)
        startActivity(link("carai://post_detail?id=1"))
        assertStack(Pages.HOME, Pages.AGREEMENT)
        AppRuntime.graph.agreements.accept(Agreements.PRIVACY)
        val p = task.last().get().let { (it as KuiklyRenderActivity).pageParams }
        router.finishAndResume { p.optString(it) }; settle()
        assertStack(Pages.HOME, Pages.POST_DETAIL)
    }

    @Test
    fun externalAppCannotPickPage() {
        create(Intent(app, MainActivity::class.java).putExtra(PageStack.EXTRA_PAGE, Pages.DEBUG).putExtra(PageStack.EXTRA_PARAMS, "{\"a\":1}"), null)
        settle()
        assertStack(Pages.HOME)
    }

    private fun link(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setClass(app, DeepLinkActivity::class.java)
    private fun startActivity(i: Intent) { create(i, null); settle() }
}
