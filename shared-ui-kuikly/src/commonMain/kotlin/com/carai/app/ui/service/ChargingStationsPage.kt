package com.carai.app.ui.service

import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.Statistic
import androidx.compose.runtime.Composable
import com.carai.app.core.location.Geo
import com.carai.app.core.util.Formats
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.common.rememberMapLauncher
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 附近充电站列表（地图 SDK 接入后在顶部嵌入地图） */
@Page(Pages.CHARGING_STATIONS)
internal class ChargingStationsPage : AppPage() {
    @Composable
    override fun Content() {
        val navigateTo = rememberMapLauncher(graph)
        val overlay = LocalOverlay.current
        // 先按上次 / 默认位置出列表，定位成功后只重算距离：定位可能要等授权或搜星，不能让整页空等
        val location = graph.core.location
        val initial = remember { location.lastLocation }
        var here by remember { mutableStateOf(initial) }
        LaunchedEffect(Unit) {
            location.current().onSuccess { here = it }.onFailure { if (here == null) overlay.toast("${it.userMessage}，已显示默认位置附近") }
        }
        val lat = here?.latitude ?: DEFAULT_LAT
        val lng = here?.longitude ?: DEFAULT_LNG
        val stations = rememberResource { graph.serviceRepository.chargingStations(lat, lng) }
        LaunchedEffect(here) { if (here !== initial) stations.reload() }
        val sorted = remember(stations.value, lat, lng) {
            stations.value.orEmpty().map { it to Geo.distanceMeters(lat, lng, it.latitude, it.longitude) }.sortedBy { it.second }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("附近充电站", topInset)
            StateView(stations.loadState, onRetry = stations::reload) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = (bottomInset + 16).dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(sorted, key = { it.first.id }) { (s, distance) ->
                        AppCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TitleText(s.name, Modifier.weight(1f))
                                Tag(if (s.fast) "快充" else "慢充", color = if (s.fast) AppColors.success else AppColors.textSecondary, icon = AppIcons.CHARGE)
                            }
                            HintText("${s.address} · ${Formats.distance(distance)}")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Statistic("空闲 / 共 ${s.totalPiles} 桩", s.freePiles.toDouble(), Modifier.weight(1f), size = AppFonts.title * 1.2f, color = if (s.freePiles > 0) AppColors.success else AppColors.textSecondary)
                                Statistic("每度电", s.centsPerKwh / 100.0, Modifier.weight(1f), prefix = "¥", decimals = 2, size = AppFonts.title * 1.2f)
                                AppButton("导航", variant = ButtonVariant.Secondary, size = ButtonSize.Medium, icon = AppIcons.NAVIGATE, pill = true) { navigateTo(s.latitude, s.longitude, s.name) }
                            }
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val DEFAULT_LAT = 22.5405
        const val DEFAULT_LNG = 113.9345
    }
}
