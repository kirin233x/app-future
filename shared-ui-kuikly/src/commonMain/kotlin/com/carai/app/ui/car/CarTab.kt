package com.carai.app.ui.car

import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.core.mask.Masker
import com.carai.app.core.result.AppError
import com.carai.app.core.result.onFailure
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.LoginPrompt
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.common.rememberMapLauncher
import com.carai.app.ui.main.MainInsets
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LoadingView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.RingProgress
import com.carai.app.uikit.components.SectionHeader
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 爱车：未登录 / 未绑车 / 加载失败 / 车况 + 快捷控车 */
@Composable
internal fun CarTab(graph: AppGraph, insets: MainInsets) {
    val session by graph.sessionManager.state.collectAsState()
    val garage by graph.vehicles.garage.collectAsState()
    val status by graph.vehicles.status.collectAsState()
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    val uid = session?.user?.id
    var error by remember(uid) { mutableStateOf<AppError?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(uid, attempt) {
        if (uid == null) return@LaunchedEffect
        error = null
        graph.vehicles.refresh().onFailure { error = it }
    }
    // 切换车辆、首次加载、绑车后刷新车况
    val current = garage.current
    LaunchedEffect(current?.vin, attempt) {
        if (current != null) graph.vehicles.refreshStatus().onFailure { overlay.toast(it.userMessage) }
    }

    Column(Modifier.fillMaxSize().background(AppColors.pageBg).padding(top = insets.top.dp)) {
        when {
            session == null -> LoginPrompt("登录并绑定车辆后，可远程查看车况与控车")
            !garage.loaded -> StateView(error?.let { LoadState.Error(it) } ?: LoadState.Loading, onRetry = { attempt++ }) {}
            current == null -> EmptyView("还没有绑定车辆", icon = AppIcons.CAR) {
                AppButton("绑定车辆", Modifier.width(160.dp)) { Router.push(Pages.BIND_VEHICLE) }
            }
            else -> {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).throttleClick {
                            scope.launch {
                                val actions = garage.vehicles.map { SheetAction(it.name + if (it.vin == current.vin) "（当前）" else "") } + SheetAction("绑定新车辆")
                                val i = overlay.actionSheet(actions, "切换车辆") ?: return@launch
                                garage.vehicles.getOrNull(i)?.let { graph.vehicles.select(it.vin) } ?: Router.push(Pages.BIND_VEHICLE)
                            }
                        },
                    ) {
                        TitleText("${current.name} ▾")
                        HintText(listOf(current.model, current.plate).filter { it.isNotEmpty() }.joinToString(" · "))
                    }
                    AppIcon(AppIcons.MORE, Modifier.throttleClick {
                        scope.launch {
                            if (overlay.actionSheet(listOf(SheetAction("解绑车辆", destructive = true)), Masker.vin(current.vin)) == 0 &&
                                overlay.confirm("解绑「${current.name}」？", "解绑后将无法远程控车", confirmText = "解绑", destructive = true)
                            ) overlay.withLoading { graph.vehicles.unbind(current.vin) }.onFailure { overlay.toast(it.userMessage) }
                        }
                    }, size = 22.dp)
                }
                Dashboard(graph, current, status, insets.bottom) { attempt++ }
            }
        }
    }
}

@Composable
private fun Dashboard(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus?, bottom: Float, onRefresh: () -> Unit) {
    val navigateTo = rememberMapLauncher(graph)
    val list = rememberLazyListState()
    TabBarScrollEffect(list)
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { AppImage(vehicle.imageUrl, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = RoundedCornerShape(AppDimens.radiusCard)) }
        if (status == null) {
            item { LoadingView(text = "正在获取车况") }
            return@LazyColumn
        }
        item {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    RingProgress(
                        status.batteryPercent / 100f, size = 104.dp, sweep = 270f,
                        color = if (status.batteryPercent <= 20) AppColors.danger else AppColors.success,
                    ) { TitleText("${status.batteryPercent}%") }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TitleText("续航 ${Formats.mileage(status.rangeKm)}")
                        HintText(if (status.charging) "充电中 · 约 ${status.chargeMinutesLeft} 分钟充满" else "未充电")
                        HintText("总里程 ${Formats.mileage(status.odometerKm)} · 车内 ${Formats.temperature(status.cabinCelsius)}")
                        HintText(
                            "更新于 ${DateTimes.relative(DateTimes.fromMillis(status.updatedAtMillis), graph.clock.now())}  刷新",
                            Modifier.throttleClick(onClick = onRefresh),
                        )
                    }
                }
            }
        }
        item {
            AppCard {
                SectionHeader("快捷控车", moreText = "全部", onMore = { Router.push(Pages.VEHICLE_CONTROL) })
                VehicleControls(graph, status, quickControls)
            }
        }
        item {
            AppCard("车辆位置") {
                BodyText(status.address)
                AppButton("导航到车", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { navigateTo(status.latitude, status.longitude, vehicle.name) }
            }
        }
        item { TireInfo(status) }
    }
}

@Composable
internal fun TireInfo(status: VehicleStatus) {
    AppCard("胎压") {
        status.tires.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t ->
                    InfoCell(t.position, "${t.kpa} kPa", if (t.normal) AppColors.textPrimary else AppColors.danger, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun InfoCell(label: String, value: String, color: Color, modifier: Modifier) {
    Row(modifier.clip(RoundedCornerShape(AppDimens.radiusSmall)).background(AppColors.subtleBg).padding(12.dp)) {
        HintText(label, Modifier.weight(1f))
        Text(value, style = TextStyle(fontSize = AppFonts.caption, color = color))
    }
}
