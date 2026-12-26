package com.carai.app.domain.report

import com.carai.app.core.i18n.LocalText
import com.carai.app.core.i18n.text
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppResult
import kotlinx.serialization.Serializable

enum class ReportPeriod(val id: String, internal val text: LocalText) {
    WEEK("week", text(zh = "近 7 天", en = "Last 7 days")), MONTH("month", text(zh = "近 30 天", en = "Last 30 days"));

    val title: String get() = text.value
}

/** 一天（近 7 天）或一段日期（近 30 天）的用量，[label] 直接用作横轴文字 */
@Serializable
data class DrivingBucket(val label: String, val distanceKm: Double = 0.0, val energyKwh: Double = 0.0)

/** 驾驶评分，满分 100 */
@Serializable
data class DrivingScore(val smooth: Double = 0.0, val eco: Double = 0.0, val safety: Double = 0.0, val focus: Double = 0.0) {
    val total: Double get() = (smooth + eco + safety + focus) / 4
}

/** [energyUse]：用电去向（行驶、空调…），单位 kWh */
@Serializable
data class DrivingReport(
    val buckets: List<DrivingBucket> = emptyList(), val durationMinutes: Int = 0,
    val score: DrivingScore = DrivingScore(), val energyUse: Map<String, Double> = emptyMap(),
) {
    val distanceKm: Double get() = buckets.sumOf { it.distanceKm }
    val energyKwh: Double get() = buckets.sumOf { it.energyKwh }

    /** 百公里电耗；没开过车时为 null */
    val consumption: Double? get() = consumptionOf(distanceKm, energyKwh)

    companion object {
        fun consumptionOf(distanceKm: Double, energyKwh: Double): Double? = if (distanceKm <= 0) null else energyKwh / distanceKm * 100
    }
}

interface DrivingReportRepository {
    suspend fun report(vin: String, period: ReportPeriod): AppResult<DrivingReport>
}

class RemoteDrivingReportRepository(private val http: HttpClient) : DrivingReportRepository {
    override suspend fun report(vin: String, period: ReportPeriod) =
        http.get<ApiEnvelope<DrivingReport>>("/vehicles/$vin/driving-report", mapOf("period" to period.id)).unwrap()
}
