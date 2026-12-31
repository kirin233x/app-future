package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.json.AppJson
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.carsale.CarConfig
import com.carai.app.domain.carsale.CarOrder
import com.carai.app.domain.carsale.CarOrderStage
import com.carai.app.domain.carsale.CarOrderTodo
import com.carai.app.domain.carsale.CarSlot
import com.carai.app.domain.carsale.SaleModel
import com.carai.app.domain.carsale.SaleOption
import com.carai.app.domain.carsale.SalePaint
import com.carai.app.domain.carsale.WishItem
import com.carai.app.domain.carsale.carPrice
import com.carai.app.domain.carsale.carSlots
import com.carai.app.domain.carsale.categories
import com.carai.app.domain.carsale.configurable
import com.carai.app.domain.carsale.findModel
import com.carai.app.domain.carsale.orderLink
import com.carai.app.domain.carsale.preferred
import com.carai.app.domain.carsale.quote
import com.carai.app.domain.carsale.savedAmount
import com.carai.app.domain.carsale.switcherOrder
import com.carai.app.domain.contract.CarBrief
import com.carai.app.domain.contract.CarGarage
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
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
    fun opensOnTheCarThenTheOrder() {
        val none = CarGarage(loaded = true)
        val owned = CarGarage(true, listOf(car, second), second)
        assertEquals("car:VIN2", carSlots(owned, listOf(order)).preferred(owned)?.key)
        assertEquals("order:O1", carSlots(none, listOf(order)).preferred(none)?.key)
        assertNull(carSlots(none, emptyList()).preferred(none), "都没有时先看购车")
        assertEquals(listOf("car:VIN1", "car:VIN2", "order:O1"), carSlots(owned, listOf(order)).map { it.key })
    }

    @Test
    fun switcherKeepsMyOrderAndPutsUrgentOrdersFirst() {
        val cars = (1..5).map { CarBrief("V$it", "车$it", "S1") }
        val garage = CarGarage(true, cars, cars[3])
        val calm = CarOrder("O2", "CarAI X5", stage = CarOrderStage.PLACED)
        val urgent = CarOrder("O3", "CarAI X7", stage = CarOrderStage.PLACED, todos = listOf(CarOrderTodo("支付尾款", urgent = true)))
        val keys = carSlots(garage, listOf(calm, urgent)).switcherOrder().map { it.key }
        assertEquals(listOf("order:O3", "car:V1", "car:V2", "car:V3", "car:V4", "car:V5", "order:O2"), keys)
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

    private val model = SaleModel(
        "X7", trims = listOf(SaleOption("long", "长续航版", priceCents = 359_800_00), SaleOption("awd", "四驱版", priceCents = 399_800_00)),
        paints = listOf(SalePaint("pearl", "白"), SalePaint("blue", "蓝", priceCents = 6_000_00)), wheels = listOf(SaleOption("w20", "20 寸"), SaleOption("w21", "21 寸", priceCents = 8_000_00)),
        orderUrl = "https://h5.example.com/new?from=app",
    )

    @Test
    fun quoteAddsUpAndFallsBackToTheStandardOption() {
        assertEquals(359_800_00, model.quote().totalCents)
        val picked = model.quote(CarConfig("X7", "awd", "blue", "w21"))
        assertEquals("¥413,800", carPrice(picked.totalCents))
        assertEquals("四驱版 · 蓝 · 21 寸", picked.summary)
        assertTrue(!picked.changed)
        val gone = model.quote(CarConfig("X7", "awd", "pink", "w21"))
        assertTrue(gone.changed, "颜色下架了要说明")
        assertEquals("pearl", gone.config.paintId)
        assertTrue(!SaleModel("M9").configurable)
    }

    @Test
    fun orderLinkCarriesTheConfigButNotThePrice() {
        assertEquals("https://h5.example.com/new?from=app&model=X7&trim=awd&paint=blue&wheel=w21", model.orderLink(CarConfig("X7", "awd", "blue", "w21")))
        assertTrue("evil" !in model.orderLink(CarConfig("X7", "a&evil=1")), "不合法的选项不能拼进地址")
        assertEquals("", SaleModel("M9").orderLink(CarConfig("M9")))
    }

    @Test
    fun wishesAreKeptPerAccountWithoutDuplicates() {
        val g = graph().login("a")
        val wishes = g.carSale.wishes
        val first = model.quote()
        val second = model.quote(CarConfig("X7", "awd"))
        wishes.save(first); wishes.save(second); wishes.save(first)
        assertEquals(listOf(first.config, second.config), wishes.items.value.map { it.config }, "新的在前，同一套只留一份")
        // 改完放回原来的位置
        val edited = model.quote(CarConfig("X7", "awd", "blue"))
        wishes.save(edited, replaceId = wishes.items.value[1].id)
        assertEquals(listOf(first.config, edited.config), wishes.items.value.map { it.config })
        g.login("b")
        assertEquals(emptyList(), wishes.items.value)
        g.login("a")
        assertEquals(2, wishes.items.value.size)
        wishes.remove(wishes.items.value[0].id)
        assertEquals(listOf(edited.config), wishes.items.value.map { it.config })
    }

    @Test
    fun cheaperHintOnlyWhenTheSameConfigDropped() {
        val quote = model.quote()
        assertEquals(500_000, WishItem("1", quote.config, quote.totalCents + 500_000).savedAmount(quote))
        assertNull(WishItem("1", quote.config, quote.totalCents).savedAmount(quote))
        assertNull(WishItem("1", quote.config, quote.totalCents + 1).savedAmount(quote.copy(changed = true)), "选项换过，价格没法比")
    }

    @Test
    fun daysLeftIgnoresPastAndBrokenDates() {
        val today = LocalDate(2026, 12, 30)
        assertEquals(29, CarOrder("1", deliveryDate = "2027-01-28").daysLeft(today))
        assertEquals(0, CarOrder("1", deliveryDate = "2026-12-30").daysLeft(today))
        for (bad in listOf("", "2026-12-29", "明天")) assertNull(CarOrder("1", deliveryDate = bad).daysLeft(today), bad)
    }
}
