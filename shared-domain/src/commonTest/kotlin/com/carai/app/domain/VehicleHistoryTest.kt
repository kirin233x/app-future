package com.carai.app.domain

import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.charging.ChargePlace
import com.carai.app.domain.charging.ChargingMonth
import com.carai.app.domain.charging.ChargingPrices
import com.carai.app.domain.charging.ChargingRecord
import com.carai.app.domain.charging.YearMonth
import com.carai.app.domain.trip.Trip
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 充电统计和行程 */
class VehicleHistoryTest {
    @Test
    fun savingsCompareWithFuelCar() {
        val one = ChargingRecord("1", energyKwh = 40.0, costCents = 5_000)
        // 500 公里 × 8 升 / 百公里 × 7.8 元 = 312 元
        assertEquals(31_200L - 5_000, ChargingMonth(listOf(one), 500.0).savedCents)
        assertNull(ChargingMonth(listOf(one), 0.0).savedCents)
        assertNull(ChargingMonth(emptyList(), 500.0).savedCents, "没充电不能算成全省了")
        assertTrue(ChargingMonth(listOf(one), 1.0).savedCents!! < 0)
    }

    @Test
    fun monthsAcrossYears() {
        val dec = YearMonth(2026, 12)
        assertEquals("2027-01", dec.plus(1).toString())
        assertEquals("2026-11", dec.plus(-1).toString())
        assertEquals(31, dec.days)
        assertEquals(28, YearMonth(2026, 2).days)
        assertTrue(dec < dec.plus(1) && dec.plus(-11) < dec)
    }

    @Test
    fun homePriceChangesCost() = runTest {
        val g = ownerGraph()
        val vin = g.vehicles.garage.value.current!!.vin
        val month = YearMonth.of(DateTimes.today(clock = g.clock)).plus(-1)
        suspend fun home() = g.car.chargingHistoryRepository.month(vin, month).getOrNull()!!.records.filter { it.place == ChargePlace.HOME }.sumOf { it.costCents }
        val before = home()
        assertTrue(before > 0)
        g.car.chargingHistoryRepository.savePrices(vin, ChargingPrices(homeCentsPerKwh = 120))
        assertEquals(before * 2, home())
        assertIs<AppError.Validation>(g.car.chargingHistoryRepository.savePrices(vin, ChargingPrices(fuelLitersPer100Km = 0.0)).errorOrNull())
        assertIs<AppError.Validation>(g.car.chargingHistoryRepository.savePrices(vin, ChargingPrices(homeCentsPerKwh = -1)).errorOrNull())
    }

    @Test
    fun assistantAnswersChargingCost() = runTest {
        val g = ownerGraph()
        suspend fun ask(text: String): AssistantReply {
            val call = assertIs<LocalPlan.Run>(g.assistantUnderstanding.understand(text)).calls.single()
            return g.assistant[call.name]!!.execute(call)
        }
        val last = assertIs<AssistantReply.Text>(ask("上个月充电花了多少钱")).text
        assertTrue(last.startsWith("上个月充了") && "¥" in last, last)
        g.vehicles.bind("LCARA100000000009")
        assertEquals("这个月没有充电记录", ask("充电花了多少钱").text)
    }

    @Test
    fun tripsCanBePagedAndDeleted() = runTest {
        val g = ownerGraph()
        val vin = g.vehicles.garage.value.current!!.vin
        val first = g.car.tripRepository.trips(vin, null, 20).getOrNull()!!
        assertEquals(20, first.items.size)
        assertTrue(first.items.zipWithNext().all { (a, b) -> a.startedAtMillis > b.startedAtMillis })
        val trip = first.items.first()
        assertEquals(trip, g.car.tripRepository.trip(vin, trip.id).getOrNull())
        g.car.tripRepository.delete(vin, trip.id)
        assertTrue(g.car.tripRepository.trip(vin, trip.id).errorOrNull() != null)
        assertTrue(g.car.tripRepository.trips("OTHER", null, 20).getOrNull()!!.items.isEmpty())
    }

    @Test
    fun tripNumbersAreSafeWhenCarDidNotMove() {
        val still = Trip("1", startedAtMillis = 10, endedAtMillis = 10)
        assertEquals(0.0, still.averageKmh)
        assertNull(still.consumption)
        assertEquals(60.0, Trip("2", 0, 1_800_000, distanceKm = 30.0).averageKmh)
        assertEquals(0L, Trip("3", 100, 0).durationMillis, "时间颠倒时不出现负数")
    }
}
