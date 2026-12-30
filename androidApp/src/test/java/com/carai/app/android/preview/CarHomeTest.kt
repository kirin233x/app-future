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
    fun slotsSwitchBetweenCarOrderAndShowroom() = open("home", """{"tab":"car"}""") {
        waitFor("快捷控车")
        waitFor("支付尾款") // 新车有急事，车况页也提醒
        tap("X1")
        waitFor("提车时一起装好")
        assertTrue("看订单时读屏还读得到车况页", !shows("快捷控车"))
        tap("选车")
        waitFor("选配 S1")
        tap("我的座驾")
        waitFor("快捷控车")
        assertTrue("切回来后海报没有收起", !shows("选配 S1"))
    }

    @Test
    fun swipingThePosterChangesTheModelAndIsRemembered() = open("home", """{"tab":"car"}""") {
        waitFor("快捷控车")
        tap("选车")
        waitFor("选配 S1")
        gesture(root, 330f, 420f, 60f, 420f, 240)
        advance(1_200)
        waitFor("选配 S5")
        assertEquals("S5", graph.carSale.lastModel)
        gesture(root, 200f, 560f, 200f, 360f, 240)
        advance(1_200)
        waitFor("百公里加速") // 上滑打开详情
    }

    @Test
    fun guestsLandOnTheShowroom() = open("home", """{"tab":"car"}""", signedIn = false) {
        waitFor("选配 S1")
        waitFor("绑定我的车")
    }

    @Test
    fun modelLinkOpensThatModel() = open("car_model", """{"id":"x7"}""", signedIn = false) {
        waitFor("选配 X7")
        assertTrue(!shows("选配 S1"))
    }

    @Test
    fun retiredModelLinkStillShowsOthers() = open("car_model", """{"id":"OLD9"}""") { waitFor("选配 S1") }

    @Test
    fun orderLinkOpensThatOrder() = open("car_order", """{"id":"CO20261201"}""") {
        waitFor("1 月 28 日")
        gesture(root, 200f, 640f, 200f, 200f, 300)
        advance(900)
        waitFor("联系交付专员")
    }

    @Test
    fun wrongOrderLinkSaysSo() = open("car_order", """{"id":"../vehicles"}""") { waitFor("没有找到这张订单") }

    @Test
    fun vehicleLinkOnlySelectsMyOwnCar() {
        open("car", """{"vin":"LNOTMINE000000001"}""") { waitFor("这辆车不在你的车库里") }
        val vin = checkNotNull(graph.vehicles.garage.value.current).vin
        open("car", """{"vin":"$vin"}""") {
            advanceUntil { graph.core.router.mainTab.value == "car" }
            assertEquals("car", graph.core.router.mainTab.value)
            assertEquals(vin, graph.vehicles.garage.value.current?.vin)
            graph.core.router.consumeMainTab()
        }
    }

    @Test
    fun categoryLinkFiltersTheWall() = open("car_models", """{"category":"suv"}""", signedIn = false) {
        waitFor("X7")
        assertTrue("别的分类也出现了：${labels()}", !shows("S5"))
    }

    /** 切换、进车型页都用已经加载的，不再出现加载中；下拉才重新请求 */
    @Test
    fun onlyPullingDownRequestsAgain() = open("home", """{"tab":"car"}""") {
        waitFor("快捷控车")
        tap("X1，有事要办")
        waitFor("提车时一起装好")
        tap("选车")
        waitFor("选配 S1")
        val before = requests()
        repeat(2) {
            tap("X1，有事要办")
            waitFor("提车时一起装好")
            tap("选车")
            advance(100)
            assertTrue("又出现了加载中：${labels()}", shows("选配 S1"))
        }
        assertEquals("切换时重新请求了", before, requests())
        tap("X1，有事要办")
        waitFor("提车时一起装好")
        gesture(root, 200f, 420f, 200f, 760f, 400)
        advanceUntil { requests() > before }
        assertEquals("下拉没有刷新，或刷新了不止一次", before + 1, requests())
    }

    private fun requests() = ShadowLog.getLogs().count { "--> " in it.msg.orEmpty() && ("/car-orders" in it.msg || "/car-models" in it.msg) }
}
