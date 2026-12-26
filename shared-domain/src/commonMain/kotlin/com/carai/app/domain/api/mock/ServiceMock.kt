package com.carai.app.domain.api.mock

import com.carai.app.core.i18n.text
import com.carai.app.core.net.HttpMethod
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
            notice = text("节假日充电高峰，建议错峰出行", "Chargers are busy over the holidays. Consider off-peak hours.").value, hotline = "4000000000",
            groups = listOf(
                ServiceGroup(text("用车服务", "Driving").value, listOf(
                    ServiceEntry("charging", text("充电地图", "Charging").value, "charging_station", link = "carai://charging_stations"),
                    ServiceEntry("maintenance", text("维保预约", "Maintenance").value, "wrench", link = "carai://booking?type=maintenance"),
                    ServiceEntry("test_drive", text("预约试驾", "Test drive").value, "steering", badge = text("新", "New").value, link = "carai://booking?type=test_drive"),
                    ServiceEntry("bookings", text("我的预约", "My bookings").value, "calendar", link = "carai://bookings"),
                    ServiceEntry("control", text("车辆控制", "Controls").value, "lock", link = "carai://vehicle_control"),
                    ServiceEntry("ai", text("AI 助手", "AI Assistant").value, "sparkle", link = "carai://assistant"),
                    ServiceEntry("etc", text("ETC 办理", "ETC").value, "road"),
                )),
                ServiceGroup(text("车主权益", "Benefits").value, listOf(
                    ServiceEntry("report", text("行车报告", "Report").value, "chart_line", link = "carai://driving_report"),
                    ServiceEntry("invoice", text("开具发票", "Invoices").value, "file"),
                    ServiceEntry("rights", text("权益中心", "Coupons").value, "crown", link = "carai://coupons"),
                    ServiceEntry("key", text("数字钥匙", "Digital key").value, "key"),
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
    val stores = HashMap<String, Store>()
    route(HttpMethod.GET, "/stores") { req ->
        val city = req.query("city").orEmpty()
        ok(listOf("体验中心", "授权服务中心", "交付中心").mapIndexed { i, n -> Store("$city-$i", "CarAI $city$n", "${city}示例大道 ${100 + i} 号", "4000000000").also { stores[it.id] = it } })
    }
    val today = DateTimes.today(clock = clock)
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
            val store = stores[r.storeId]
            ok(Booking("b${bookings.size + 1}", r.type, store?.name.orEmpty(), r.date, "待确认", store?.phone.orEmpty(), cancellable = true).also { bookings.add(0, it) })
        }
    }
}
