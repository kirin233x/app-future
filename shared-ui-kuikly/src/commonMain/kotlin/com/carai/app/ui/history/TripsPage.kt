package com.carai.app.ui.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.tr
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.trip.Trip
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.DescriptionItem
import com.carai.app.uikit.components.Descriptions
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.StatisticRow
import com.carai.app.uikit.components.Timeline
import com.carai.app.uikit.components.TimelineItem
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 行程记录：每次出行的起止、里程、电耗 */
@Page(Pages.TRIPS)
internal class TripsPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val list = remember { Paginator<Trip>(scope, keyOf = { it.id }) { cursor, size -> graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.tripRepository.trips(it.vin, cursor, size) } } }
        LaunchedEffect(Unit) { list.refresh() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("行程记录", "Trips"), topInset)
            PagingList(
                list, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                verticalSpacing = 12.dp, emptyText = tr("还没有行程记录", "No trips yet"),
            ) { t ->
                AppCard(DateTimes.formatMillis(t.startedAtMillis, "MM-dd HH:mm"), onClick = {
                    scope.launch { if (Router.pushForResult<Boolean>(Pages.TRIP_DETAIL, mapOf("id" to t.id)) == true) list.refresh() }
                }) {
                    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                        Route(t)
                        HintText(listOfNotNull(tr("${Formats.number(t.distanceKm, 1)} 公里", "${Formats.number(t.distanceKm, 1)} km"), minutesText((t.durationMillis / 60_000).toInt()), tr("用电 ${Formats.number(t.energyKwh, 1)} 度", "${Formats.number(t.energyKwh, 1)} kWh used"), t.score?.let { tr("$it 分", "Score $it") }).joinToString(" · "), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun Route(t: Trip) {
    fun place(name: String) = name.ifEmpty { tr("未知地点", "Unknown place") }
    fun time(millis: Long) = DateTimes.formatMillis(millis, "HH:mm")
    Timeline(listOf(TimelineItem(place(t.from), time(t.startedAtMillis)), TimelineItem(place(t.to), time(t.endedAtMillis))))
}

/** 行程详情。参数：id。删除后把 true 交回上一页 */
@Page(Pages.TRIP_DETAIL)
internal class TripDetailPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val trip = rememberResource(id) { graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.tripRepository.trip(it.vin, id) } }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("行程详情", "Trip details"), topInset)
            StateView(trip.loadState, onRetry = trip::reload) { trip.value?.let { Detail(it) } }
        }
    }

    @Composable
    private fun Detail(t: Trip) {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        fun delete() = scope.launch {
            if (!overlay.confirm(tr("删除这条行程？", "Delete this trip?"), tr("删除后不能恢复，行车报告里的统计不受影响", "This can't be undone. Driving report statistics are not affected."), confirmText = tr("删除", "Delete"), destructive = true)) return@launch
            overlay.withLoading { graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.tripRepository.delete(it.vin, t.id) } }
                .onSuccess { Router.back(true) }.onFailure { overlay.toast(it.userMessage) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "route") { AppCard(DateTimes.formatMillis(t.startedAtMillis, "yyyy-MM-dd")) { Route(t) } }
            item(key = "stats") {
                AppCard {
                    StatisticRow(3) { i ->
                        val size = AppFonts.title * 1.1f
                        when (i) {
                            0 -> Statistic(tr("里程", "Distance"), t.distanceKm, unit = "km", decimals = 1, size = size, align = Alignment.CenterHorizontally)
                            1 -> Statistic(tr("时长", "Duration"), t.durationMillis / 60_000.0, unit = tr("分钟", "min"), size = size, align = Alignment.CenterHorizontally)
                            else -> Statistic(tr("百公里电耗", "Per 100 km"), t.consumption, unit = tr("度", "kWh"), decimals = 1, size = size, align = Alignment.CenterHorizontally)
                        }
                    }
                }
            }
            item(key = "drive") {
                AppCard(tr("驾驶情况", "Driving behavior"), subtitle = t.score?.let { tr("评分 $it 分", "Score $it") } ?: tr("行程太短，没有评分", "Trip too short to score")) {
                    Descriptions(
                        listOf(
                            DescriptionItem(tr("电量", "Battery"), "${t.fromPercent}% → ${t.toPercent}%"), DescriptionItem(tr("用电", "Energy used"), tr("${Formats.number(t.energyKwh, 1)} 度", "${Formats.number(t.energyKwh, 1)} kWh")),
                            DescriptionItem(tr("平均速度", "Average speed"), "${Formats.number(t.averageKmh)} km/h"), DescriptionItem(tr("最高速度", "Top speed"), "${t.maxSpeedKmh} km/h"),
                            DescriptionItem(tr("急加速", "Hard acceleration"), tr("${t.hardAccelerations} 次", "${t.hardAccelerations}")), DescriptionItem(tr("急刹车", "Hard braking"), tr("${t.hardBrakes} 次", "${t.hardBrakes}")), DescriptionItem(tr("急转弯", "Sharp turns"), tr("${t.sharpTurns} 次", "${t.sharpTurns}")),
                        ),
                    )
                }
            }
            item(key = "delete") { AppButton(tr("删除行程", "Delete trip"), Modifier.fillMaxWidth(), variant = ButtonVariant.Danger) { delete() } }
        }
    }
}
