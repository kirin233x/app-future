package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.ok
import com.carai.app.domain.report.DrivingBucket
import com.carai.app.domain.report.DrivingReport
import com.carai.app.domain.report.DrivingScore
import com.carai.app.domain.report.ReportPeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

/** 行车报告；有一天没开车 */
internal fun MockHttpEngine.installReport(clock: AppClock) {
    val distances = listOf(32.4, 28.0, 0.0, 41.5, 36.2, 86.0, 54.3)
    route(HttpMethod.GET, "/vehicles/{vin}/driving-report") { req ->
        req.authed {
            val week = req.query("period") != ReportPeriod.MONTH.id
            val step = if (week) 1 else 5
            val count = if (week) 7 else 6
            val today = DateTimes.today(clock = clock)
            val buckets = List(count) { i ->
                val date = today.minus((count - 1 - i) * step, DateTimeUnit.DAY)
                val km = distances[i] * step
                DrivingBucket("${date.monthNumber}/${date.dayOfMonth}", km, km * (0.128 + i * 0.004))
            }
            val energy = buckets.sumOf { it.energyKwh }
            ok(DrivingReport(
                buckets, durationMinutes = (buckets.sumOf { it.distanceKm } * 1.7).toInt(), score = DrivingScore(86.0, 78.0, 92.0, 88.0),
                energyUse = mapOf("行驶" to energy * 0.78, "空调" to energy * 0.15, "其他" to energy * 0.07),
            ))
        }
    }
}
