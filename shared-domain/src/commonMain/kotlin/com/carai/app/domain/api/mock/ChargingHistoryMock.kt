package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.ok
import com.carai.app.domain.charging.ChargePlace
import com.carai.app.domain.charging.ChargingMonth
import com.carai.app.domain.charging.ChargingPrices
import com.carai.app.domain.charging.ChargingRecord
import com.carai.app.domain.charging.YearMonth
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlin.math.roundToLong

/** 充电记录：默认车辆近四个月每 4 天充一次，每三次有一次在公共充电站；其它车没有记录 */
internal fun MockHttpEngine.installChargingHistory(clock: AppClock, cars: MockCars) {
    val owner = cars.vehicles.first().vin
    val today = DateTimes.today(clock = clock)
    val prices = HashMap<String, ChargingPrices>()
    val records = List(30) { i ->
        val public = i % 3 == 0
        val kwh = if (public) 42.5 + i % 5 else 28.0 + i % 7
        val start = today.minus(i * 4 + 1, DateTimeUnit.DAY).atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds() + (if (public) 14 else 23) * 3_600_000L
        ChargingRecord(
            "ch$i", if (public) ChargePlace.PUBLIC else ChargePlace.HOME, if (public) "科技园超充站（深南大道与科苑路交叉口西北侧地面停车场）" else "", start,
            if (public) 38 else 310, kwh, 22 + i % 9, if (public) 80 else 90, if (public) (kwh * 145).roundToLong() else 0,
        )
    }
    route(HttpMethod.GET, "/vehicles/{vin}/charging-records") { req ->
        req.authed {
            val price = prices[req.path("vin")] ?: ChargingPrices()
            val list = records.filter { req.path("vin") == owner && YearMonth.of(DateTimes.fromMillis(it.startedAtMillis).let { t -> DateTimes.parseLocal(DateTimes.format(t, "yyyy-MM-dd HH:mm"), "yyyy-MM-dd HH:mm")!!.date }).toString() == req.query("month") }
                .map { if (it.place == ChargePlace.HOME) it.copy(costCents = (it.energyKwh * price.homeCentsPerKwh).roundToLong()) else it }
            ok(ChargingMonth(list, distanceKm = list.sumOf { it.energyKwh } * 6.9, prices = price))
        }
    }
    route(HttpMethod.PUT, "/vehicles/{vin}/charging-prices") { req -> req.authed { ok(req.body<ChargingPrices>().also { prices[req.path("vin")] = it }) } }
}
