package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.json.AppJson
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.carsale.CarOrder
import com.carai.app.domain.carsale.CarOrderStage
import com.carai.app.domain.carsale.CarSlot
import com.carai.app.domain.carsale.carSlots
import com.carai.app.domain.carsale.categories
import com.carai.app.domain.carsale.findModel
import com.carai.app.domain.carsale.preferred
import com.carai.app.domain.carsale.shownIn
import com.carai.app.domain.contract.CarBrief
import com.carai.app.domain.contract.CarGarage
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CarSaleTest {
    private fun graph() = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))
    private fun AppGraph.login(id: String = "u1") = apply { sessionManager.login(Session("token-$id", user = User(id, "用户"))) }

    private val car = CarBrief("VIN1", "座驾", "CarAI S1")
    private val second = CarBrief("VIN2", "通勤", "CarAI S1")
    private val order = CarOrder("O1", "X1", stage = CarOrderStage.PRODUCING)

    @Test
    fun modelsNeedNoLoginAndLinkIdIgnoresCase() = runTest {
        val models = assertNotNull(graph().carSale.carSaleRepository.models().getOrNull())
        assertEquals("X7", models.findModel(" x7 ")?.id)
        assertNull(models.findModel("not_exist"))
        assertEquals(models.map { it.category }.distinct(), models.categories())
        assertTrue(models.all { it.posterUrl.isNotEmpty() })
    }

    @Test
    fun ordersKeepOnlyWaitingOnesAndClearOnLogout() = runTest {
        val g = graph()
        assertEquals(emptyList(), g.carSale.orders.refresh().getOrNull(), "没登录不该发请求")
        g.login()
        g.carSale.orders.refresh()
        val waiting = g.carSale.orders.waiting.value
        assertTrue(waiting.isNotEmpty() && waiting.all { it.waiting })
        assertNotNull(waiting.first().urgent)
        assertEquals(waiting.first(), g.carSale.orders.find(waiting.first().id))
        g.logout()
        assertEquals(emptyList(), g.carSale.orders.waiting.value)
    }

    @Test
    fun switchingBackDoesNotRequestAgain() = runTest {
        val requests = mutableListOf<String>()
        fun engine(path: String, body: String) = { _: Any -> requests += path; MockHttpEngine.json(200, """{"code":0,"data":[$body]}""") }
        val models = engine("car-models", """{"id":"X7"}""")
        val orders = engine("car-orders", """{"id":"O1","stage":"producing"}""")
        val http = MockHttpEngine().on(null, "/car-models") { models(it) }.on(null, "/car-orders") { orders(it) }
        val g = AppGraph(CoreGraph.forTest(httpEngine = http), AppConfig(useMockApi = false)).login()
        repeat(3) { g.carSale.models.ensure(); g.carSale.orders.ensure() }
        assertEquals(listOf("car-models", "car-orders"), requests)
        g.carSale.orders.expire()
        assertTrue(g.carSale.orders.waiting.value.isNotEmpty(), "过期后仍然显示")
        g.carSale.orders.ensure()
        g.carSale.models.refresh()
        assertEquals(listOf("car-orders", "car-models"), requests.drop(2))
    }

    @Test
    fun orderFromLinkIsCheckedBeforeRequest() = runTest {
        val g = graph().login()
        assertEquals("CO20261201", g.carSale.orders.load("CO20261201").getOrNull()?.id)
        assertIs<AppError.Business>(g.carSale.orders.load("NOPE").errorOrNull())
        for (bad in listOf("", "../vehicles", "a/b", "a?x=1", "x".repeat(65))) assertIs<AppError.Validation>(g.carSale.orders.load(bad).errorOrNull(), bad)
    }

    @Test
    fun networkErrorIsReturnedNotThrown() = runTest {
        val g = AppGraph(CoreGraph.forTest(httpEngine = MockHttpEngine().on(null, "/car-models") { MockHttpEngine.networkError() }), AppConfig(useMockApi = false))
        assertIs<AppError.Network>(g.carSale.carSaleRepository.models().errorOrNull())
    }

    @Test
    fun lastViewedModelIsKeptPerAccount() {
        val g = graph().login("a")
        g.carSale.lastModel = "X7"
        g.login("b")
        assertEquals("", g.carSale.lastModel)
        g.login("a")
        assertEquals("X7", g.carSale.lastModel)
    }

    @Test
    fun opensOnTheCarThenTheOrderThenTheShowroom() {
        val none = CarGarage(loaded = true)
        val owned = CarGarage(true, listOf(car, second), second)
        assertEquals("car:VIN2", carSlots(owned, listOf(order)).preferred(owned)?.key)
        assertEquals("order:O1", carSlots(none, listOf(order)).preferred(none)?.key)
        assertEquals(CarSlot.Showroom, carSlots(none, emptyList()).preferred(none))
        assertNull(carSlots(none, emptyList(), showroom = false).preferred(none))
    }

    @Test
    fun crowdedSlotsKeepTheSelectedOneAndTheOrder() {
        val cars = (1..4).map { CarBrief("V$it", "车$it", "S1") }
        val all = carSlots(CarGarage(true, cars, cars[0]), listOf(order))
        fun keys(selected: String?) = all.shownIn(3, selected, "V1").map { it.key }
        assertEquals(listOf("car:V1", "car:V2", "order:O1", "showroom"), keys("car:V1"))
        assertEquals(listOf("car:V1", "car:V4", "order:O1", "showroom"), keys("car:V4"), "选中的要在，先后顺序不变")
        assertEquals(all.take(2), all.take(2).shownIn(3, null, null))
    }

    @Test
    fun paintedFollowsTheStageAndUnknownStageIsSafe() {
        val painted = CarOrderStage.steps.map { CarOrder("1", stage = it).painted }
        assertEquals(painted.sorted(), painted)
        assertEquals(0f, painted.first())
        assertEquals(1f, painted.last())
        val future = AppJson.decodeFromString(CarOrder.serializer(), """{"id":"1","stage":"inspecting"}""")
        assertEquals(CarOrderStage.UNKNOWN, future.stage)
        assertNull(future.step)
        assertTrue(future.waiting, "认不出的状态仍然要显示出来")
    }
}
