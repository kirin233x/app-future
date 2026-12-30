package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.carsale.CarAddon
import com.carai.app.domain.carsale.CarOrder
import com.carai.app.domain.carsale.CarOrderStage
import com.carai.app.domain.carsale.CarOrderStep
import com.carai.app.domain.carsale.CarOrderTodo
import com.carai.app.domain.carsale.SaleBenefit
import com.carai.app.domain.carsale.SaleFeature
import com.carai.app.domain.carsale.SaleModel
import com.carai.app.domain.carsale.SaleOption
import com.carai.app.domain.carsale.SalePaint
import com.carai.app.domain.carsale.SaleSpec
import com.carai.app.domain.carsale.carPrice

private const val ART = "assets://carsale"

/** 购车：在售车型不用登录；订单要登录。图片在安装包的 `carsale` 目录，都是演示车模渲染的示例 */
internal fun MockHttpEngine.installCarSale() {
    fun paint(id: String, zh: String, en: String, swatch: String, price: Long = 0) = SalePaint(id, mockText(zh, en), swatch, "$ART/$id.webp", price * 100)
    fun paints() = listOf(
        paint("pearl", "珍珠白", "Pearl white", "#ECEEF0"), paint("graphite", "石墨黑", "Graphite", "#24282E", 6_000), paint("blue", "星空蓝", "Night blue", "#1F3F86", 6_000),
        paint("copper", "熔岩橙", "Lava", "#A8441F", 8_000), paint("sage", "山野绿", "Sage", "#4D6A57", 8_000),
    )
    fun wheels() = listOf(
        SaleOption("w20", mockText("20 寸星芒轮毂", "20-inch Star"), mockText("低风阻", "Low drag")),
        SaleOption("w21", mockText("21 寸锻造轮毂", "21-inch Forged"), mockText("轻量化一体锻造", "Light, forged in one piece"), 8_000_00),
    )
    fun interiors() = listOf(
        SaleOption("black", mockText("曜石黑", "Obsidian"), mockText("环保皮革", "Vegan leather")),
        SaleOption("sand", mockText("暖沙米", "Warm sand"), mockText("Nappa 真皮", "Nappa leather"), 12_000_00),
    )
    fun benefits() = listOf(
        SaleBenefit(mockText("选装基金", "Options credit"), "10,000", mockText("元", "yuan")), SaleBenefit(mockText("置换补贴", "Trade-in bonus"), "8,000", mockText("元", "yuan")),
        SaleBenefit(mockText("增换购尾款减免", "Returning owner discount"), "20,000", mockText("元", "yuan")), SaleBenefit(mockText("金融方案", "Financing"), "60", mockText("期低息", "months, low rate")),
    )

    /** [yuan] 是长续航版的价格，0 表示还没定价，也不能选配 */
    fun model(id: String, category: String, slogan: String, yuan: Long, range: Int, sprint: String, seats: Int) = SaleModel(
        id, "CarAI $id", category, slogan, price = if (yuan > 0) carPrice(yuan * 100) else "", posterUrl = "$ART/poster_${id.lowercase()}.webp",
        specs = listOf(
            SaleSpec(mockText("综合续航", "Range"), "$range km"), SaleSpec(mockText("零百加速", "0–100 km/h"), "$sprint s"), SaleSpec(mockText("座位", "Seats"), mockText("$seats 座", "$seats")),
        ),
        benefitText = if (yuan > 0) mockText("购车权益至高 38,000 元", "Up to ¥38,000 in benefits") else mockText("即将公布价格", "Price coming soon"),
        benefits = benefits(), benefitPeriod = mockText("活动时间：即日起至 1 月 31 日", "Until Jan 31"),
        features = listOf(
            SaleFeature(mockText("锻造轮毂", "Forged wheels"), mockText("轻量化一体锻造", "Light, forged in one piece"), "$ART/feature_wheel.webp"),
            SaleFeature(mockText("分体式灯组", "Split headlights"), mockText("迎宾光语", "Welcome light show"), "$ART/feature_light.webp"),
        ),
        advisorPhone = "4000000000", detailUrl = "https://h5.example.com/car-detail?model=$id",
        trims = if (yuan == 0L) emptyList() else listOf(
            SaleOption("long", mockText("长续航版", "Long range"), mockText("$range km · 后驱", "$range km · RWD"), yuan * 100),
            SaleOption("awd", mockText("四驱性能版", "Performance AWD"), mockText("${range - 50} km · 双电机四驱", "${range - 50} km · dual motor"), (yuan + 40_000) * 100),
        ),
        paints = paints(), wheels = wheels(), interiors = interiors(), orderUrl = "https://h5.example.com/car-order/new",
    )

    fun models(): List<SaleModel> {
        val sedan = mockText("轿车", "Sedan")
        return listOf(
            model("S1", sedan, mockText("智能运动轿车", "Smart sport sedan"), 199_800, 620, "5.9", 5),
            model("S5", sedan, mockText("豪华智慧轿车", "Smart luxury sedan"), 249_800, 680, "4.6", 5),
            model("S7", sedan, mockText("行政旗舰轿车", "Executive flagship"), 329_800, 735, "3.4", 5),
            model("X1", "SUV", mockText("全能都市 SUV", "All-round city SUV"), 229_800, 600, "6.4", 5),
            model("X5", "SUV", mockText("豪华智慧 SUV", "Smart luxury SUV"), 289_800, 650, "5.2", 5),
            model("X7", "SUV", mockText("六座旗舰 SUV", "Six-seat flagship SUV"), 359_800, 702, "4.8", 6),
            // 还没定价，不能选配
            model("M9", "MPV", mockText("家庭旗舰 MPV", "Family flagship MPV"), 0, 660, "6.1", 7),
        )
    }

    fun orders() = listOf(
        CarOrder(
            "CO20261201", "X1", "CarAI X1", mockText("长续航版 · 熔岩橙 · 20 寸星芒轮毂 · 曜石黑内饰", "Long range · Lava · 20-inch Star · Obsidian"), stage = CarOrderStage.PRODUCING,
            configBrief = mockText("长续航版 · 熔岩橙", "Long range · Lava"), deliveryText = mockText("1 月 28 日", "Jan 28"), deliveryDate = "2027-01-28",
            steps = listOf(
                CarOrderStep(CarOrderStage.PLACED, mockText("12 月 1 日", "Dec 1")), CarOrderStep(CarOrderStage.LOCKED, mockText("12 月 8 日", "Dec 8")),
                CarOrderStep(CarOrderStage.PRODUCING, mockText("进行中", "In progress")), CarOrderStep(CarOrderStage.SHIPPING, mockText("预计 1 月 20 日", "About Jan 20")),
                CarOrderStep(CarOrderStage.READY, mockText("预计 1 月 28 日", "About Jan 28")),
            ),
            deliveryCenter = mockText("CarAI 深圳交付中心", "CarAI Shenzhen"),
            sketchUrl = "$ART/sketch.webp", imageUrl = "$ART/copper.webp", tint = "#6A4431",
            todos = listOf(
                CarOrderTodo(mockText("支付尾款", "Pay the balance"), mockText("1 月 20 日截止", "Due Jan 20"), mockText("去支付", "Pay"), "https://h5.example.com/car-order/pay?id=CO20261201", urgent = true),
                CarOrderTodo(mockText("充电桩勘测", "Charger survey"), mockText("建议于交付前完成", "Best done before delivery"), mockText("预约", "Book"), "https://h5.example.com/charger-survey"),
            ),
            addons = listOf(
                CarAddon("p1", mockText("便携交流充电枪", "Portable charger"), "¥122.10", "https://picsum.photos/seed/goods1/600/600"),
                CarAddon("p2", mockText("车载冰箱", "Car fridge"), "¥195.20", "https://picsum.photos/seed/goods2/600/600"),
                CarAddon("p4", mockText("四季通用脚垫", "Floor mats"), "¥341.40", "https://picsum.photos/seed/goods4/600/600"),
            ),
            addonHint = mockText("1 月 18 日前下单，可随车安装", "Order by Jan 18 to have it fitted"),
            contractUrl = "https://h5.example.com/car-order?id=CO20261201", advisorPhone = "4000000000",
        ),
        CarOrder("CO20250301", "S1", "CarAI S1", stage = CarOrderStage.DELIVERED, imageUrl = "$ART/blue.webp"),
    )
    route(HttpMethod.GET, "/car-models") { ok(models()) }
    route(HttpMethod.GET, "/car-orders") { req -> req.authed { ok(orders()) } }
    route(HttpMethod.GET, "/car-orders/{id}") { req ->
        req.authed { orders().firstOrNull { it.id == req.path("id") }?.let { ok(it) } ?: fail(40401, mockText("没有找到这张订单", "We couldn't find this order")) }
    }
}
