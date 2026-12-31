package com.carai.app.android.preview

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.ui.runtime.AppRuntime
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowLog

/** 爱车页顶部的「爱车 / 购车」、横划卡、全屏海报，以及从外部链接直接打开的几个页面 */
internal class CarHomeTest : PageTest() {
    private val graph get() = AppRuntime.graph
    private lateinit var activity: KuiklyRenderActivity
    private val root: View get() = activity.window.decorView

    private fun labels() = screenReaderNodes(root).map { it.label }
    private fun shows(text: String) = labels().any { text in it }
    private fun find(v: View, label: String): View? =
        if (v.contentDescription?.toString() == label) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it), label) } }

    private fun waitFor(text: String) {
        advanceUntil { shows(text) }
        assertTrue("没有出现「$text」：${labels()}", shows(text))
    }

    private fun tap(name: String) {
        advanceUntil { buttons(root, name).isNotEmpty() }
        val (x, y) = center(root, checkNotNull(buttons(root, name).firstOrNull()) { "没有能点的「$name」：${labels()}" })
        gesture(root, x, y, x, y, 60)
        advance(900)
    }

    private fun open(page: String, params: String = "{}", signedIn: Boolean = true, check: () -> Unit) {
        prepare()
        if (!signedIn) graph.sessionManager.logout()
        graph.carSale.lastModel = ""
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, page).putExtra(PageStack.EXTRA_PARAMS, params)).setup()
        activity = controller.get()
        try { check() } finally {
            controller.pause().stop().destroy()
            advance(100)
        }
    }

    @After
    fun restore() { graph.carSale.lastModel = "" }

    /** 点名称展开横划卡，再点一张 */
    private fun switchTo(from: String, to: String) {
        tap(from)
        tap(to)
    }

    @Test
    fun cardsSwitchBetweenCarAndOrder() = open("home", """{"tab":"car"}""") {
        waitFor("快捷控车")
        waitFor("支付尾款") // 订单有急事，车况页也提醒
        switchTo("我的座驾", "CarAI X1 支付尾款")
        waitFor("交付进度")
        assertTrue("看订单时读屏还读得到车况页", !shows("快捷控车"))
        switchTo("CarAI X1", "我的座驾")
        waitFor("快捷控车")
        assertTrue("切回来后订单没有收起", !shows("交付进度"))
        tap("我的座驾")
        waitFor("预计交付")
        tap("我的座驾") // 再点一次名称是收起
        assertTrue("横划卡没有收起", !shows("预计交付"))
    }

    @Test
    fun shopIsAlwaysOneTapAway() = open("home", """{"tab":"car"}""") {
        waitFor("快捷控车")
        tap("购车")
        waitFor("CarAI S1")
        assertTrue(!shows("快捷控车"))
        tap("我的座驾，有待办事项")
        waitFor("快捷控车")
    }

    /** 车再多，「购车」也一直在，每辆都能在横划卡里找到 */
    @Test
    fun manyCarsNeverPushTheShopAway() {
        prepare()
        val extra = (1..4).map { "LTESTCAR00000000$it" }
        runBlocking { extra.forEach { graph.vehicles.bind(it) } }
        try {
            open("home", """{"tab":"car"}""") {
                waitFor("快捷控车")
                assertTrue(graph.vehicles.garage.value.vehicles.size >= 5)
                assertTrue("看不到购车：${labels()}", buttons(root, "购车").isNotEmpty())
                tap(checkNotNull(graph.vehicles.garage.value.current).name)
                waitFor("228km") // 打开时停在正在看的那张
                repeat(4) { gesture(root, 100f, 180f, 330f, 180f, 200); advance(600) }
                waitFor("CarAI X1 支付尾款") // 有事要办的订单排第一
            }
        } finally { runBlocking { extra.forEach { graph.vehicles.unbind(it) } } }
    }

    /** 数据旧了，看到它时在后台换新，不出现加载中；看不见时不请求 */
    @Test
    fun oldDataIsRefreshedQuietlyOnlyWhileShowing() = open("home", """{"tab":"car"}""") {
        waitFor("快捷控车")
        switchTo("我的座驾", "CarAI X1 支付尾款")
        waitFor("交付进度")
        switchTo("CarAI X1", "我的座驾")
        waitFor("快捷控车")
        val before = requests()
        graph.carSale.orders.expire()
        advance(3_000)
        assertEquals("看不见订单还在请求", before, requests())
        switchTo("我的座驾", "CarAI X1 支付尾款")
        assertTrue("切回来要马上显示，不是加载中", shows("交付进度"))
        advanceUntil { requests() > before }
        assertEquals("旧了没有更新", before + 1, requests())
        assertTrue("静默更新时内容不能消失", shows("交付进度"))
    }

    @Test
    fun guestsCanStillOpenTheCarTab() = open("home", """{"tab":"car"}""", signedIn = false) {
        waitFor("CarAI S1")
        waitFor("绑定我的车")
        gesture(root, 84f, 49f, 84f, 49f, 60)
        advance(900)
        assertTrue("没登录点爱车要能看到登录提示：${labels()}", !shows("CarAI S1") && shows("登录"))
    }

    @Test
    fun swipingThePosterChangesTheModelAndIsRemembered() = open("car_model") {
        waitFor("CarAI S1")
        gesture(root, 330f, 420f, 60f, 420f, 240)
        advance(1_200)
        waitFor("CarAI S5")
        assertEquals("S5", graph.carSale.lastModel)
        tap("SUV")
        waitFor("CarAI X1")
        gesture(root, 200f, 700f, 200f, 200f, 300)
        gesture(root, 200f, 700f, 200f, 200f, 300)
        waitFor("限时购车权益") // 往下滚是顾问和权益
    }

    @Test
    fun configuringAddsUpAndGoesIntoTheWishList() {
        prepare()
        graph.carSale.wishes.items.value.forEach { graph.carSale.wishes.remove(it.id) }
        open("car_config", """{"model":"X7"}""") {
            waitFor("¥359,800")
            tap("四驱性能版")
            tap("星空蓝")
            waitFor("¥405,800")
            tap("加入心愿单")
            advanceUntil { graph.carSale.wishes.items.value.isNotEmpty() }
            assertEquals("awd" to "blue", graph.carSale.wishes.items.value.single().config.let { it.trimId to it.paintId })
        }
        open("car_wishes") {
            waitFor("CarAI X7")
            waitFor("¥405,800")
            tap("编辑")
            tap("删除")
            waitFor("心愿单为空")
        }
    }

    @Test
    fun sharedPosterLeavesOutPrivateDetails() = open("car_order_share", """{"id":"CO20261201"}""") {
        waitFor("扫码了解同款车型")
        waitFor("预计 1 月 28 日交付")
        for (private in listOf("CO20261201", "尾款", "¥", "深圳交付中心")) assertTrue("海报上不该有「$private」", !shows(private))
        tap("显示预计交付时间")
        assertTrue("关掉后还显示交付时间", !shows("预计 1 月 28 日"))
    }

    @Test
    fun garageHighlightsTheSelectedOne() = open("car_bays", """{"selected":"order:CO20261201"}""") {
        waitFor("CarAI X1 当前选中")
        waitFor("我的车辆")
        waitFor("选购新车")
    }

    /** 车库里拖动手柄排序，横划卡也按这个顺序 */
    @Test
    fun carsCanBeReordered() {
        prepare()
        runBlocking { graph.vehicles.bind("LTESTCAR000000005") }
        try {
            open("car_bays") {
                tap("排序")
                val before = graph.vehicles.garage.value.vehicles.map { it.vin }
                val name = graph.vehicles.garage.value.vehicles.first().name
                val (x, y) = center(root, checkNotNull(find(root, "拖动 $name")) { "${labels()}" })
                gesture(root, x, y, x, y + 90, 400)
                advanceUntil { graph.vehicles.garage.value.vehicles.map { it.vin } != before }
                assertEquals("第一辆应该排到第二", before[0], graph.vehicles.garage.value.vehicles[1].vin)
                tap("完成")
                waitFor("我的车辆")
            }
        } finally { runBlocking { graph.vehicles.unbind("LTESTCAR000000005") } }
    }

    @Test
    fun guestsLandOnTheShowroom() = open("home", """{"tab":"car"}""", signedIn = false) {
        waitFor("CarAI S1")
        waitFor("绑定我的车")
    }

    @Test
    fun modelLinkOpensThatModel() = open("car_model", """{"id":"x7"}""", signedIn = false) {
        waitFor("CarAI X7")
        assertTrue(!shows("CarAI S1"))
    }

    @Test
    fun retiredModelLinkStillShowsOthers() = open("car_model", """{"id":"OLD9"}""") { waitFor("CarAI S1") }

    @Test
    fun orderLinkOpensThatOrder() = open("car_order", """{"id":"CO20261201"}""") {
        waitFor("1 月 28 日")
        gesture(root, 200f, 640f, 200f, 200f, 300)
        advance(900)
        waitFor("待办事项")
    }

    @Test
    fun wrongOrderLinkSaysSo() = open("car_order", """{"id":"../vehicles"}""") { waitFor("未找到该订单") }

    @Test
    fun vehicleLinkOnlySelectsMyOwnCar() {
        open("car", """{"vin":"LNOTMINE000000001"}""") { waitFor("该车辆不在你的车库中") }
        val vin = checkNotNull(graph.vehicles.garage.value.current).vin
        open("car", """{"vin":"$vin"}""") {
            advanceUntil { graph.core.router.mainTab.value == "car" }
            assertEquals("car", graph.core.router.mainTab.value)
            assertEquals(vin, graph.vehicles.garage.value.current?.vin)
            graph.core.router.consumeMainTab()
        }
    }

    @Test
    fun categoryLinkOpensThatCategory() = open("car_model", """{"category":"mpv"}""", signedIn = false) { waitFor("CarAI M9") }

    /** 切换、进车型页都用已经加载的，不再出现加载中；下拉才重新请求 */
    @Test
    fun onlyPullingDownRequestsAgain() = open("home", """{"tab":"car"}""") {
        waitFor("快捷控车")
        switchTo("我的座驾", "CarAI X1 支付尾款")
        waitFor("交付进度")
        val before = requests()
        repeat(2) {
            switchTo("CarAI X1", "我的座驾")
            waitFor("快捷控车")
            switchTo("我的座驾", "CarAI X1 支付尾款")
            waitFor("交付进度")
        }
        assertEquals("切换时重新请求了", before, requests())
        gesture(root, 200f, 300f, 200f, 480f, 300) // 拉 180 就要能触发，顶栏多高都一样
        advanceUntil { requests() > before }
        assertEquals("下拉没有刷新，或刷新了不止一次", before + 1, requests())
    }

    private fun requests() = ShadowLog.getLogs().count { "--> " in it.msg.orEmpty() && ("/car-orders" in it.msg || "/car-models" in it.msg) }

    /** 按在标签、海报、参数、按钮上往下拉都能刷新，每次只刷新一次；轻轻一拉不刷新 */
    @Test
    fun theShopRefreshesWhereverThePullStarts() = open("home", """{"tab":"car"}""") {
        waitFor("快捷控车")
        tap("购车")
        waitFor("CarAI S1")
        for (y in listOf(110f, 250f, 420f, 600f, 690f)) {
            val before = requests()
            gesture(root, 200f, y, 200f, y + 60f, 300)
            advance(900)
            assertEquals("从 $y 轻轻一拉就刷新了", before, requests())
            gesture(root, 200f, y, 200f, y + 190f, 400)
            advanceUntil { requests() > before }
            advance(1_500)
            assertEquals("从 $y 往下拉没有刷新，或刷新了不止一次", before + 1, requests())
        }
        advanceUntil { !shows("正在刷新") }
        assertTrue("刷新完圆片没有收起", !shows("正在刷新"))
    }

    /** 车名长短不一，「购车」不能左右动 */
    @Test
    fun shopStaysInPlaceWhateverTheCarIsCalled() = open("home", """{"tab":"car"}""") {
        waitFor("快捷控车")
        fun x() = center(root, buttons(root, "购车").first()).first
        val at = x()
        switchTo("我的座驾", "CarAI X1 支付尾款")
        waitFor("交付进度")
        assertEquals(at, x(), 0.5f)
        val car = checkNotNull(graph.vehicles.garage.value.current)
        try {
            for (name in listOf("小白", "周末带娃露营专用的大车")) {
                runBlocking { graph.vehicles.update(car.vin, name = name) }
                switchTo("CarAI X1", name)
                waitFor("快捷控车")
                assertEquals("名称是「$name」时动了", at, x(), 0.5f)
                switchTo(name, "CarAI X1 支付尾款")
                waitFor("交付进度")
            }
        } finally { runBlocking { graph.vehicles.update(car.vin, name = car.name) } }
    }
}
