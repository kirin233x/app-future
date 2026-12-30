package com.carai.app.android.preview

import android.content.Intent
import android.view.View
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.ui.runtime.AppRuntime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

/** 爱车页顶部的车位条、全屏海报，以及从外部链接直接打开的几个页面 */
internal class CarHomeTest : PageTest() {
    private val graph get() = AppRuntime.graph
    private lateinit var activity: KuiklyRenderActivity
    private val root: View get() = activity.window.decorView

    private fun labels() = screenReaderNodes(root).map { it.label }
    private fun shows(text: String) = labels().any { text in it }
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

    @Test
    fun slotsSwitchBetweenCarAndOrder() = open("home", """{"tab":"car"}""") {
        waitFor("快捷控车")
        waitFor("支付尾款") // 订单有急事，车况页也提醒
        tap("CarAI X1")
        waitFor("预计交付")
        assertTrue("看订单时读屏还读得到车况页", !shows("快捷控车"))
        tap("我的座驾")
        waitFor("快捷控车")
        assertTrue("切回来后订单没有收起", !shows("预计交付"))
        tap("选车")
        advance(500)
        assertEquals("选车是单独的一页", "car_model", shadowOf(activity).nextStartedActivity?.getStringExtra(PageStack.EXTRA_PAGE))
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
        tap("CarAI X1")
        waitFor("预计交付")
        val before = requests()
        repeat(2) {
            tap("我的座驾")
            waitFor("快捷控车")
            tap("CarAI X1")
            waitFor("预计交付")
        }
        assertEquals("切换时重新请求了", before, requests())
        gesture(root, 200f, 300f, 200f, 640f, 400)
        advanceUntil { requests() > before }
        assertEquals("下拉没有刷新，或刷新了不止一次", before + 1, requests())
    }

    private fun requests() = ShadowLog.getLogs().count { "--> " in it.msg.orEmpty() && ("/car-orders" in it.msg || "/car-models" in it.msg) }
}
