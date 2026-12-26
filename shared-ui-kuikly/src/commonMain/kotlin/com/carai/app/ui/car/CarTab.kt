package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.tr
import com.carai.app.core.result.AppError
import com.carai.app.core.result.onFailure
import com.carai.app.core.mask.Masker
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.GarageState
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.ui.common.LoginPrompt
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 爱车：未登录 / 未绑车 / 加载失败 / 车况面板（见 [VehicleDashboard]） */
@Composable
internal fun CarTab(graph: AppGraph, insets: MainInsets) {
    val session by graph.sessionManager.state.collectAsState()
    val garage by graph.vehicles.garage.collectAsState()
    val status by graph.vehicles.status.collectAsState()
    val overlay = LocalOverlay.current
    val uid = session?.user?.id
    var error by remember(uid) { mutableStateOf<AppError?>(null) }
    var attempt by remember { mutableStateOf(0) }

    LaunchedEffect(uid, attempt) {
        if (uid == null) return@LaunchedEffect
        error = null
        graph.vehicles.refresh().onFailure { error = it }
    }
    var statusError by remember(garage.current?.vin) { mutableStateOf<AppError?>(null) }
    // 切换车辆、首次加载、绑车后刷新车况
    val current = garage.current
    LaunchedEffect(current?.vin, attempt) {
        statusError = null
        if (current != null) graph.vehicles.refreshStatus().onFailure {
            statusError = it
            // 已有车况时保留旧数据，只提示；没有时由整页错误态提示
            if (graph.vehicles.status.value != null) overlay.toast(it.userMessage)
        }
    }

    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        // 顶部氛围色：随主题包变化，向下淡入页面底色
        Box(Modifier.fillMaxWidth().height(380.dp).background(Brush.verticalGradient(listOf(AppColors.brandSoft, AppColors.pageBg))))
        Column(Modifier.fillMaxSize().padding(top = insets.top.dp)) {
            when {
                session == null -> LoginPrompt(tr("登录并绑定车辆后，可远程查看车况与控车", "Sign in and add your vehicle to check its status and control it remotely"))
                !garage.loaded -> StateView(error?.let { LoadState.Error(it) } ?: LoadState.Loading, onRetry = { attempt++ }, loading = { DashboardSkeleton() }) {}
                current == null -> EmptyView(tr("还没有绑定车辆", "No vehicle yet"), icon = AppIcons.CAR) {
                    AppButton(tr("绑定车辆", "Add vehicle"), Modifier.width(160.dp)) { Router.push(Pages.BIND_VEHICLE) }
                    AppButton(tr("别人授权给我的车", "Vehicles shared with me"), variant = ButtonVariant.Text) { Router.push(Pages.GARAGE) }
                }
                else -> {
                    VehicleHeader(graph, garage, current)
                    VehicleDashboard(graph, current, status, statusError, insets.bottom) { attempt++ }
                }
            }
        }
    }
}

/** 车辆名（点击切换车辆）+ 更多操作 */
@Composable
private fun VehicleHeader(graph: AppGraph, garage: GarageState, current: Vehicle) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope("car_header")
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).throttleClick {
                scope.launch {
                    val cars = garage.vehicles.map { SheetAction(it.name, icon = AppIcons.CAR, description = it.model, selected = it.vin == current.vin) }
                    val i = overlay.actionSheet(cars + SheetAction(tr("绑定新车辆", "Add a vehicle"), icon = AppIcons.ADD), tr("切换车辆", "Switch vehicle")) ?: return@launch
                    garage.vehicles.getOrNull(i)?.let { graph.vehicles.select(it.vin) } ?: Router.push(Pages.BIND_VEHICLE)
                }
            },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                Text(current.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.title * 1.15f, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
                AppIcon(AppIcons.ARROW_DOWN, size = AppDimens.iconS, tint = AppColors.textSecondary)
            }
            Text(
                listOf(current.model, current.plate).filter { it.isNotEmpty() }.joinToString(" · "),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary),
            )
        }
        AppIconButton(AppIcons.SPARKLE, tr("助手", "Assistant")) { Router.push(Pages.ASSISTANT) }
        AppIconButton(AppIcons.MORE, tr("更多", "More")) {
            scope.launch {
                when (overlay.actionSheet(listOf(SheetAction(tr("管理车辆", "Manage vehicles"), icon = AppIcons.SETTINGS), SheetAction(if (current.borrowed) tr("归还车辆", "Return vehicle") else tr("解绑车辆", "Remove vehicle"), icon = AppIcons.LINK, destructive = true)), Masker.vin(current.vin))) {
                    0 -> Router.push(Pages.GARAGE)
                    1 -> unbindVehicle(overlay, current, graph.vehicles::unbind)
                }
            }
        }
    }
}
