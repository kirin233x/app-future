package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.carsale.CarAddon
import com.carai.app.domain.carsale.CarOrder
import com.carai.app.domain.carsale.CarOrderStage
import com.carai.app.domain.carsale.CarOrderTodo
import com.carai.app.domain.carsale.SaleModel
import com.carai.app.domain.carsale.SalePaint
import com.carai.app.domain.carsale.SaleSpec

private const val ART = "assets://carsale"

/** 购车：在售车型不用登录；订单要登录。图片在安装包的 `carsale` 目录，都是演示车模渲染的示例 */
internal fun MockHttpEngine.installCarSale() {
    fun paints() = listOf(
        SalePaint("pearl", mockText("珍珠白", "Pearl white"), "#ECEEF0", "$ART/pearl.webp"),
        SalePaint("graphite", mockText("石墨黑", "Graphite"), "#24282E", "$ART/graphite.webp"),
        SalePaint("sage", mockText("山野绿", "Sage"), "#4D6A57", "$ART/sage.webp"),
    )
    fun model(id: String, category: String, slogan: String, price: String, range: String, sprint: String, seats: String) = SaleModel(
        id, category = category, slogan = slogan, price = price, posterUrl = "$ART/poster_${id.lowercase()}.webp",
        specs = listOf(
            SaleSpec(mockText("续航", "Range"), "$range km"), SaleSpec(mockText("百公里加速", "0–100 km/h"), "$sprint s"), SaleSpec(mockText("座位", "Seats"), seats),
        ),
        sketchUrl = "$ART/sketch.webp", paints = paints(), configUrl = "https://h5.example.com/car-config?model=$id",
    )

    fun models(): List<SaleModel> {
        val sedan = mockText("轿车", "Sedan")
        return listOf(
            model("S1", sedan, mockText("入夜，才刚开始", "The night is just starting"), "¥199,800", "620", "5.9", "5"),
            model("S5", sedan, mockText("每一面都好看", "Good from every angle"), "¥249,800", "680", "4.6", "5"),
            model("S7", sedan, mockText("安静，也是力量", "Quiet is a kind of power"), "¥329,800", "735", "3.4", "5"),
            model("X1", "SUV", mockText("山就在前面", "The mountains are right there"), "¥229,800", "600", "6.4", "5"),
            model("X5", "SUV", mockText("往草地深处去", "Go where the grass is tall"), "¥289,800", "650", "5.2", "5"),
            model("X7", "SUV", mockText("一家人的远方", "Far away, together"), "¥359,800", "702", "4.8", "6"),
            // 还没定价
            model("M9", "MPV", mockText("人到齐了，就出发", "Everyone's here. Let's go"), "", "660", "6.1", "7"),
        )
    }

    fun orders() = listOf(
        CarOrder(
            "CO20261201", "X1", mockText("长续航 · 熔岩橙 · 20 寸轮毂", "Long range · Lava · 20-inch wheels"), CarOrderStage.PRODUCING,
            deliveryText = mockText("1 月 28 日", "Jan 28"), deliveryHint = mockText("前后提车，日期有变会通知你", "Around this date. We'll tell you if it changes"),
            sketchUrl = "$ART/sketch.webp", imageUrl = "$ART/copper.webp", tint = "#ECD2C3",
            todos = listOf(
                CarOrderTodo(mockText("支付尾款", "Pay the balance"), mockText("1 月 20 日前付清，按时提车", "Pay by Jan 20 to pick up on time"), mockText("去付款", "Pay"), "https://h5.example.com/car-order/pay?id=CO20261201", urgent = true),
                CarOrderTodo(mockText("预约充电桩勘测", "Book a charger survey"), mockText("建议提车前办好", "Best done before pickup"), mockText("预约", "Book"), "https://h5.example.com/charger-survey"),
            ),
            addons = listOf(
                CarAddon("p1", mockText("便携交流充电枪", "Portable charger"), "¥122.10", "https://picsum.photos/seed/goods1/600/600"),
                CarAddon("p2", mockText("车载冰箱", "Car fridge"), "¥195.20", "https://picsum.photos/seed/goods2/600/600"),
                CarAddon("p4", mockText("四季通用脚垫", "Floor mats"), "¥341.40", "https://picsum.photos/seed/goods4/600/600"),
            ),
            addonHint = mockText("1 月 18 日前下单，提车当天就在车上", "Order by Jan 18 and it's in the car at pickup"),
            contractUrl = "https://h5.example.com/car-order?id=CO20261201", advisorPhone = "4000000000",
        ),
        CarOrder("CO20250301", "S1", stage = CarOrderStage.DELIVERED, imageUrl = "$ART/blue.webp"),
    )
    route(HttpMethod.GET, "/car-models") { ok(models()) }
    route(HttpMethod.GET, "/car-orders") { req -> req.authed { ok(orders()) } }
    route(HttpMethod.GET, "/car-orders/{id}") { req ->
        req.authed { orders().firstOrNull { it.id == req.path("id") }?.let { ok(it) } ?: fail(40401, mockText("没有找到这张订单", "We couldn't find this order")) }
    }
}
