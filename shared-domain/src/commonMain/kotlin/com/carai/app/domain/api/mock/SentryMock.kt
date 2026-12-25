package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.sentry.SentryEvent
import com.carai.app.domain.sentry.SentryEventType

/** 哨兵事件：默认车辆 24 条，部分没有录像；有一条是这个版本不认识的类型 */
internal fun MockHttpEngine.installSentry(clock: AppClock, cars: MockCars) {
    val owner = cars.vehicles.first().vin
    val types = SentryEventType.entries.map { it.id } + "drone_nearby"
    val events = MutableList(24) { i ->
        SentryEvent(
            "se$i", types[(i + 3) % types.size], clock.nowMillis() - (i * 19 + 2) * 3_600_000L, if (i % 5 == 4) "" else "深圳市南山区科技园地下停车场 B2 层东侧 128 号车位",
            List(1 + i % 4) { n -> "https://picsum.photos/seed/sentry$i-$n/800/450" }, if (i % 3 == 2) "" else "https://www.w3schools.com/html/mov_bbb.mp4", read = i >= 2,
        )
    }
    fun of(vin: String) = if (vin == owner) events.toList() else emptyList()
    route(HttpMethod.GET, "/vehicles/{vin}/sentry-events") { req -> req.authed { ok(of(req.path("vin")).pageOf(req)) } }
    route(HttpMethod.GET, "/vehicles/{vin}/sentry-events/{id}") { req ->
        req.authed {
            val i = events.indexOfFirst { it.id == req.path("id") }
            if (i < 0 || req.path("vin") != owner) fail(40401, "这条记录已经删除了")
            else ok(events[i].copy(read = true).also { events[i] = it })
        }
    }
    route(HttpMethod.DELETE, "/vehicles/{vin}/sentry-events/{id}") { req -> req.authed { events.removeAll { it.id == req.path("id") }; ok(true) } }
}
