package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.json.AppJson
import com.carai.app.core.net.IDEMPOTENCY_KEY_HEADER
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.service.Booking
import com.carai.app.domain.service.BookingDate
import com.carai.app.domain.service.BookingRequest
import com.carai.app.domain.service.BookingType
import com.carai.app.domain.service.ChargingStation
import com.carai.app.domain.service.FoundPlace
import com.carai.app.domain.service.ServiceEntry
import com.carai.app.domain.service.ServiceGroup
import com.carai.app.domain.service.ServiceHome
import com.carai.app.domain.service.Store
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** 服务：入口配置、充电站、门店、预约 */
internal fun MockHttpEngine.installService(clock: AppClock) {
    route(HttpMethod.GET, "/service/home") {
        ok(ServiceHome(
            notice = mockText("节假日充电高峰，建议错峰出行", "Chargers are busy over the holidays. Consider off-peak hours."), hotline = "4000000000",
            floor = AppJson.parseToJsonElement(FLOOR),
            groups = listOf(
                ServiceGroup(mockText("用车服务", "Driving"), listOf(
                    ServiceEntry("charging", mockText("充电地图", "Charging"), "charging_station", link = "carai://charging_stations"),
                    ServiceEntry("maintenance", mockText("维保预约", "Maintenance"), "wrench", link = "carai://booking?type=maintenance"),
                    ServiceEntry("test_drive", mockText("预约试驾", "Test drive"), "steering", badge = mockText("新", "New"), link = "carai://booking?type=test_drive"),
                    ServiceEntry("bookings", mockText("我的预约", "My bookings"), "calendar", link = "carai://bookings"),
                    ServiceEntry("control", mockText("车辆控制", "Controls"), "lock", link = "carai://vehicle_control"),
                    ServiceEntry("ai", mockText("AI 助手", "AI Assistant"), "sparkle", link = "carai://assistant"),
                    ServiceEntry("etc", mockText("ETC 办理", "ETC"), "road"),
                )),
                ServiceGroup(mockText("车主权益", "Benefits"), listOf(
                    ServiceEntry("report", mockText("行车报告", "Report"), "chart_line", link = "carai://driving_report"),
                    ServiceEntry("invoice", mockText("开具发票", "Invoices"), "file"),
                    ServiceEntry("rights", mockText("权益中心", "Coupons"), "crown", link = "carai://coupons"),
                    ServiceEntry("key", mockText("数字钥匙", "Digital key"), "key"),
                )),
            ),
        ))
    }
    route(HttpMethod.GET, "/charging-stations") { req ->
        val lat = req.query("lat")?.toDoubleOrNull() ?: 22.54
        val lng = req.query("lng")?.toDoubleOrNull() ?: 113.93
        ok(listOf("科技园超充站", "万象城地下充电站", "滨海公交场站", "海岸城慢充站", "体育中心充电站").mapIndexed { i, name ->
            ChargingStation("s$i", name, "示例路 ${i * 12 + 8} 号", lat + 0.006 * (i + 1), lng - 0.004 * i, freePiles = (i * 3 + 3) % 7, totalPiles = 8 + i, centsPerKwh = 98L + i * 15, fast = i != 3)
        })
    }
    route(HttpMethod.GET, "/places") { req ->
        val words = req.query("keyword").orEmpty()
        ok(PLACES.filter { words in it.name || words in it.address || it.address in words })
    }
    val stores = HashMap<String, Store>()
    route(HttpMethod.GET, "/stores") { req ->
        val city = req.query("city").orEmpty()
        ok(listOf("体验中心", "授权服务中心", "交付中心").mapIndexed { i, n -> Store("$city-$i", "CarAI $city$n", "${city}示例大道 ${100 + i} 号", "4000000000", 22.53 + 0.01 * i, 113.94 + 0.01 * i).also { stores[it.id] = it } })
    }
    val today = DateTimes.today(clock = clock)
    val created = HashMap<String, Booking>()
    val cars = HashMap<String, String?>()
    val bookings = mutableListOf(
        Booking("b2", BookingType.TEST_DRIVE, "CarAI 深圳市体验中心", DateTimes.format(today.plus(3, DateTimeUnit.DAY)), "已确认", "4000000000", cancellable = true),
        Booking("b1", BookingType.MAINTENANCE, "CarAI 深圳市授权服务中心", DateTimes.format(today.minus(40, DateTimeUnit.DAY)), "已完成", "4000000000"),
    )
    route(HttpMethod.GET, "/bookings") { req -> req.authed { ok(bookings.pageOf(req)) } }
    route(HttpMethod.POST, "/bookings/{id}/cancel") { req ->
        req.authed {
            val i = bookings.indexOfFirst { it.id == req.path("id") && it.cancellable }
            if (i < 0) fail(40901, "这个预约不能取消了，请联系门店")
            else { bookings[i] = bookings[i].copy(status = "已取消", cancellable = false); ok(bookings[i]) }
        }
    }
    route(HttpMethod.PUT, "/bookings/{id}") { req ->
        req.authed {
            val i = bookings.indexOfFirst { it.id == req.path("id") && it.cancellable }
            if (i < 0) fail(40901, "这个预约不能改期了，请联系门店")
            else { bookings[i] = bookings[i].copy(date = req.body<BookingDate>().date, status = "待确认"); ok(bookings[i]) }
        }
    }
    route(HttpMethod.POST, "/bookings") { req ->
        req.authed {
            val r = req.body<BookingRequest>()
            val key = req.header(IDEMPOTENCY_KEY_HEADER).orEmpty()
            created[key]?.let { return@authed ok(it) }
            if (bookings.any { it.type == r.type && it.date == r.date && it.cancellable && cars[it.id] == r.vin }) return@authed fail(40902, "这一天已经有预约了，可以在「我的预约」里修改")
            val store = stores[r.storeId]
            val booking = Booking("b${bookings.size + 1}", r.type, store?.name.orEmpty(), r.date, "待确认", store?.phone.orEmpty(), cancellable = true)
            bookings.add(0, booking)
            cars[booking.id] = r.vin
            if (key.isNotEmpty()) created[key] = booking
            ok(booking)
        }
    }
}

private val FLOOR get() = """{"version":1,"id":"winter_check","ui":{"type":"Column","children":[
  {"type":"Text","props":{"text":"${mockText("冬季用车准备", "Get ready for winter")}","style":"title"}},
  {"type":"Text","props":{"text":"${mockText("到店免费检测 {{items}} 项，活动到 {{end}}", "Free {{items}}-point check until {{end}}")}","style":"caption"}},
  {"type":"List","props":{"source":"${'$'}ref:tips"},"children":[{"type":"ListItem","props":{"title":"{{item.name}}","subtitle":"{{item.tip}}"},"action":{"tool":"open_link","args":{"link":"carai://booking?type=maintenance"}}}]},
  {"type":"Button","props":{"label":"${mockText("预约到店", "Book a visit")}"},"action":{"tool":"open_link","args":{"link":"carai://booking?type=maintenance"}}}
]},"data":{"items":18,"end":"2026-12-31","tips":[
  {"name":"${mockText("胎压", "Tyre pressure")}","tip":"${mockText("气温每降 10 度，胎压约降 0.1 bar", "Drops about 0.1 bar per 10°C")}"},
  {"name":"${mockText("电池预热", "Battery warm-up")}","tip":"${mockText("出发前 20 分钟开启，充电更快", "Start 20 minutes before leaving to charge faster")}"}
]}}"""

private val PLACES = listOf(
    FoundPlace("深圳湾公园", "深圳市南山区滨海大道", 22.5186, 113.9460),
    FoundPlace("科技园", "深圳市南山区科苑路 15 号", 22.5405, 113.9345),
    FoundPlace("深圳北站", "深圳市龙华区致远中路 28 号", 22.6097, 114.0291),
    FoundPlace("宝安国际机场", "深圳市宝安区领航四路", 22.6393, 113.8107),
)
