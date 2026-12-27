package com.carai.app.ui.service

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.util.Formats
import com.carai.app.domain.contract.Place
import com.carai.app.domain.contract.PlaceSource
import com.carai.app.domain.service.StationFilter
import com.carai.app.domain.service.StationWish
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.common.rememberMapLauncher
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 附近充电站列表（地图 SDK 接入后在顶部嵌入地图） */
@Page(Pages.CHARGING_STATIONS)
internal class ChargingStationsPage : AppPage() {
    @Composable
    override fun Content() {
        val navigateTo = rememberMapLauncher(graph)
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        // 先按上次 / 默认位置出列表，定位成功后只重算距离：定位可能要等授权或搜星，不能让整页空等
        val places = graph.service.places
        val initial = remember { places.recent() ?: places.default }
        var here by remember { mutableStateOf(initial) }
        LaunchedEffect(Unit) {
            // 定位期间用户可能已经自己选了地点，不能盖掉
            places.locate().onSuccess { if (here === initial) here = it }.onFailure { if (here.source == PlaceSource.DEFAULT) overlay.toast(i18n("service_default_area", it.userMessage)) }
        }
        val (lat, lng) = here.gcj02
        val stations = rememberResource { graph.service.serviceRepository.chargingStations(lat, lng) }
        LaunchedEffect(here) { if (here !== initial) stations.reload() }
        var filter by remember { mutableStateOf(StationWish.parse(params.optString("filter"))) }
        val shown = remember(stations.value, lat, lng, filter) { filter.apply(stations.value.orEmpty(), lat, lng) }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("common_chargers_nearby"), topInset)
            Column(Modifier.fillMaxWidth().background(AppColors.cardBg).padding(readablePadding())) {
                ListItem(i18n("service_near_place", here.name), i18n("service_change_place"), icon = AppIcons.LOCATION, onClick = {
                    scope.launch { Router.pushForResult<Place>(Pages.PLACE_PICKER)?.let { here = it } }
                })
            }
            // 筛选条跟顶栏连成一片：标签的底色和页面底色太接近，直接放在页面上看不清
            val selected = buildSet { if (filter.fastOnly) add(0); if (filter.freeOnly) add(1); if (filter.cheapest) add(2) }
            ChipGroup(
                listOf(i18n("service_fast"), i18n("service_available"), i18n("service_cheapest_first")), selected, { filter = StationFilter(fastOnly = 0 in it, freeOnly = 1 in it, cheapest = 2 in it) },
                Modifier.fillMaxWidth().background(AppColors.cardBg).padding(readablePadding(top = 4.dp, bottom = 12.dp)), multiSelect = true,
            )
            StateView(stations.loadState, onRetry = stations::reload) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (shown.isEmpty()) item(key = "empty") { EmptyView(if (stations.value.isNullOrEmpty()) i18n("service_no_stations") else i18n("service_no_stations_match")) }
                    items(shown, key = { it.station.id }) { (s, distance) ->
                        AppCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TitleText(s.name, Modifier.weight(1f))
                                Tag(if (s.fast) i18n("service_fast") else i18n("service_slow"), color = if (s.fast) AppColors.success else AppColors.textSecondary, icon = AppIcons.CHARGE)
                            }
                            HintText("${s.address} · ${Formats.distance(distance)}")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Statistic(i18n("service_free_of", s.totalPiles), s.freePiles.toDouble(), Modifier.weight(1f), size = AppFonts.title * 1.2f, color = if (s.freePiles > 0) AppColors.success else AppColors.textSecondary)
                                Statistic(i18n("service_per_kwh"), s.centsPerKwh / 100.0, Modifier.weight(1f), prefix = "¥", decimals = 2, size = AppFonts.title * 1.2f)
                                s.place?.let { place -> AppButton(i18n("common_navigate"), variant = ButtonVariant.Secondary, size = ButtonSize.Medium, icon = AppIcons.NAVIGATE, pill = true) { navigateTo(place) } }
                            }
                        }
                    }
                }
            }
        }
    }
}
