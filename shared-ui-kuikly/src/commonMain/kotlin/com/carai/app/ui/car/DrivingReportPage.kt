package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.domain.report.DrivingReport
import com.carai.app.domain.report.ReportPeriod
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.StatisticRow
import com.carai.app.uikit.components.graphics.BarChart
import com.carai.app.uikit.components.graphics.ChartSeries
import com.carai.app.uikit.components.graphics.ChartSlice
import com.carai.app.uikit.components.graphics.DonutChart
import com.carai.app.uikit.components.graphics.LineChart
import com.carai.app.uikit.components.graphics.RadarAxis
import com.carai.app.uikit.components.graphics.RadarChart
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlin.math.roundToInt

/** 行车报告：里程、电耗、用电去向、驾驶评分 */
@Page(Pages.DRIVING_REPORT)
internal class DrivingReportPage : AppPage() {
    @Composable
    override fun Content() {
        var period by remember { mutableStateOf(params.optString("filter").let { id -> ReportPeriod.entries.find { it.id == id } } ?: ReportPeriod.WEEK) }
        val report = rememberResource(period) { load(period) }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("car_driving_report"), topInset)
            Box(Modifier.padding(readablePadding(top = 12.dp))) {
                SegmentedControl(ReportPeriod.entries.map { it.title }, period.ordinal, Modifier.fillMaxWidth()) { period = ReportPeriod.entries[it] }
            }
            Box(Modifier.weight(1f)) { StateView(report.loadState, onRetry = report::reload) { report.value?.let { Report(it) } } }
        }
    }

    private suspend fun load(period: ReportPeriod): AppResult<DrivingReport> =
        graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.drivingReportRepository.report(it.vin, period) }

    @Composable
    private fun Report(r: DrivingReport) {
        val labels = r.buckets.map { it.label }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
            item {
                AppCard {
                    StatisticRow(3) { i ->
                        val size = AppFonts.title * 1.1f
                        when (i) {
                            0 -> Statistic(i18n("car_total_distance"), r.distanceKm, unit = "km", decimals = 1, size = size, align = Alignment.CenterHorizontally)
                            1 -> Statistic(i18n("common_per100_km"), r.consumption, unit = "kWh", decimals = 1, size = size, align = Alignment.CenterHorizontally)
                            else -> Statistic(i18n("car_driving_time"), r.durationMinutes / 60.0, unit = i18n("car_hour_unit"), decimals = 1, size = size, align = Alignment.CenterHorizontally)
                        }
                    }
                }
            }
            item { AppCard(i18n("common_distance")) { BarChart(labels, listOf(ChartSeries(i18n("common_distance"), r.buckets.map { it.distanceKm.oneDecimal() })), unit = " km") } }
            item {
                AppCard(i18n("common_per100_km"), subtitle = i18n("car_distance_hint")) {
                    LineChart(labels, listOf(ChartSeries(i18n("car_energy_use"), r.buckets.map { DrivingReport.consumptionOf(it.distanceKm, it.energyKwh)?.oneDecimal() })), includeZero = false, unit = " kWh")
                }
            }
            item { AppCard(i18n("car_where_energy_went")) { DonutChart(r.energyUse.map { ChartSlice(it.key, it.value.oneDecimal()) }, unit = " kWh", centerLabel = i18n("car_total_energy")) } }
            item {
                AppCard(i18n("car_driving_score"), subtitle = i18n("car_overall_score", r.score.total.roundToInt())) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        RadarChart(listOf(i18n("car_smooth"), i18n("car_efficient"), i18n("car_safe"), i18n("car_focused")).map { RadarAxis(it) }, listOf(ChartSeries(i18n("car_score"), r.score.run { listOf(smooth, eco, safety, focus) })))
                    }
                }
            }
        }
    }

    private fun Double.oneDecimal() = (this * 10).roundToInt() / 10.0
}
