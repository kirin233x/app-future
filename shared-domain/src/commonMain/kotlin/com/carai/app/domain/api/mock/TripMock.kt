package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.trip.Trip

private const val HOUR = 3_600_000L
private const val MINUTE = 60_000L

/** 行程：默认车辆 45 条，有很短的、没有终点名称的；其它车没有 */
internal fun MockHttpEngine.installTrip(clock: AppClock, cars: MockCars) {
    val owner = cars.vehicles.first().vin
    val places = listOf("科技园地下停车场 B2", "海岸城购物中心", "南山区实验学校（桃源校区）东门临时停车位", "深圳湾公园 3 号停车场", "")
    val now = clock.nowMillis()
    val trips = mutableListOf<Trip>().apply {
        repeat(45) { i ->
            val km = if (i % 7 == 6) 0.6 else 8.4 + (i * 13) % 37
            val start = now - (i + 1) * 11 * HOUR
            val percent = 88 - (i * 7) % 50
            add(
                Trip(
                    "t$i", start, start + (km * 2.1 * MINUTE).toLong() + 4 * MINUTE, places[i % places.size], places[(i + 1) % places.size], km, km * 0.142, percent, percent - (km * 0.2).toInt(),
                    if (km < 1) 32 else 68 + i % 40, if (km < 1) null else 78 + (i * 5) % 22, i % 3, (i + 1) % 2, i % 4 / 3,
                ),
            )
        }
    }
    fun of(vin: String) = if (vin == owner) trips.toList() else emptyList()
    route(HttpMethod.GET, "/vehicles/{vin}/trips") { req -> req.authed { ok(of(req.path("vin")).pageOf(req)) } }
    route(HttpMethod.GET, "/vehicles/{vin}/trips/{id}") { req ->
        req.authed { of(req.path("vin")).firstOrNull { it.id == req.path("id") }?.let { ok(it) } ?: fail(40401, "这条行程已经删除了") }
    }
    route(HttpMethod.DELETE, "/vehicles/{vin}/trips/{id}") { req -> req.authed { trips.removeAll { it.id == req.path("id") }; ok(true) } }
}
