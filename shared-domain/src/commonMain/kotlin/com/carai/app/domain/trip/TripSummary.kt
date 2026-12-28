package com.carai.app.domain.trip

import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.report.DrivingReport
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.VehicleManager
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** 汇总哪几天的行程。日期按手机所在时区，一周从周一开始 */
enum class TripRange(val id: String) {
    TODAY("today"), YESTERDAY("yesterday"),
    THIS_WEEK("this_week"), LAST_WEEK("last_week"),
    LAST_7_DAYS("last_7_days"), PREVIOUS_7_DAYS("previous_7_days");

    /** 第一天和最后一天。这周只到今天 */
    fun days(today: LocalDate): ClosedRange<LocalDate> {
        val monday = today.minus(today.dayOfWeek.ordinal, DateTimeUnit.DAY)
        fun ago(days: Int) = today.minus(days, DateTimeUnit.DAY)
        return when (this) {
            TODAY -> today..today
            YESTERDAY -> ago(1)..ago(1)
            THIS_WEEK -> monday..today
            LAST_WEEK -> monday.minus(7, DateTimeUnit.DAY)..monday.minus(1, DateTimeUnit.DAY)
            LAST_7_DAYS -> ago(6)..today
            PREVIOUS_7_DAYS -> ago(13)..ago(7)
        }
    }
}

/** 一天的合计。没开车的那天是 0 次 0 公里 */
data class TripDay(val date: LocalDate, val trips: Int = 0, val distanceKm: Double = 0.0)

data class TripSummary(val range: TripRange, val days: List<TripDay>, val energyKwh: Double, val durationMillis: Long) {
    val trips: Int get() = days.sumOf { it.trips }
    val distanceKm: Double get() = days.sumOf { it.distanceKm }
    /** 百公里电耗；没开过车时为 null */
    val consumption: Double? get() = DrivingReport.consumptionOf(distanceKm, energyKwh)
}

/** 把行程明细按天合计。删掉的行程不算在内，所以可能比行车报告少 */
class TripSummaries(private val trips: TripRepository, private val vehicles: VehicleManager, private val clock: AppClock) {
    suspend fun of(range: TripRange): AppResult<TripSummary> {
        val span = range.days(DateTimes.today(clock = clock))
        val vin = when (val r = vehicles.currentFor(SharePermission.RECORDS)) {
            is AppResult.Failure -> return r
            is AppResult.Success -> r.value.vin
        }
        val found = LinkedHashMap<String, Trip>()
        var cursor: String? = null
        repeat(MAX_PAGES) {
            val page = when (val r = trips.trips(vin, cursor, PAGE_SIZE)) {
                is AppResult.Failure -> return r
                is AppResult.Success -> r.value
            }
            // 翻页时有新行程，会重复出现，按编号去掉
            page.items.filter { it.date in span }.forEach { found[it.id] = it }
            cursor = page.nextKey
            // 新的在前：翻到更早的日期就够了
            if (cursor == null || page.items.lastOrNull()?.let { it.date < span.start } == true) return AppResult.Success(summary(range, span, found.values))
        }
        return AppResult.Failure(AppError.Validation(i18n("history_trips_incomplete")))
    }

    private fun summary(range: TripRange, span: ClosedRange<LocalDate>, all: Collection<Trip>): TripSummary {
        val byDay = all.groupBy { it.date }
        val days = generateSequence(span.start) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= span.endInclusive }
        return TripSummary(range, days.map { d -> byDay[d].orEmpty().let { t -> TripDay(d, t.size, t.sumOf { it.distanceKm }) } }.toList(), all.sumOf { it.energyKwh }, all.sumOf { it.durationMillis })
    }

    /** 跨过零点的算在出发那天 */
    private val Trip.date: LocalDate get() = DateTimes.fromMillis(startedAtMillis).toLocalDateTime(DateTimes.timeZone()).date

    private companion object {
        const val PAGE_SIZE = 50
        const val MAX_PAGES = 6
    }
}
