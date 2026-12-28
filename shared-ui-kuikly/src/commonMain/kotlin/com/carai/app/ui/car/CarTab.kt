package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.mask.Masker
import com.carai.app.core.result.AppError
import com.carai.app.core.result.onFailure
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.GarageState
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.ui.common.LocalAssistantAnchor
import com.carai.app.ui.common.LoginPrompt
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.common.MeAvatar
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppGuide
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.GuideStep
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.overlay.overlayAnchor
import com.carai.app.uikit.components.overlay.rememberOverlayAnchor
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
    // 不用账号 id：同一个账号重新登录时车库也清空了，要重新拉
    val loginId = session?.loginId
    var error by remember(loginId) { mutableStateOf<AppError?>(null) }
    var attempt by remember { mutableStateOf(0) }

    LaunchedEffect(loginId, attempt) {
        if (loginId == null) return@LaunchedEffect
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
            if (graph.vehicles.status.value != null) overlay.showError(it)
        }
    }

    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        // 顶部氛围色：随主题包变化，向下淡入页面底色
        Box(Modifier.fillMaxWidth().height(380.dp).background(Brush.verticalGradient(listOf(AppColors.brandSoft, AppColors.pageBg))))
        // 有车时顶部由 VehicleDashboard 排：3D 画面要铺到状态栏下面
        val vehicleShown = session != null && garage.loaded && current != null
        Column(Modifier.fillMaxSize().padding(top = if (vehicleShown) 0.dp else insets.top.dp)) {
            // 有车时头像在车辆名旁边
            if (!vehicleShown) MeAvatar(graph, Modifier.padding(start = 10.dp, top = 4.dp))
            when {
                session == null -> LoginPrompt(i18n("car_login_hint"))
                !garage.loaded -> StateView(error?.let { LoadState.Error(it) } ?: LoadState.Loading, onRetry = { attempt++ }, loading = { DashboardSkeleton() }) {}
                current == null -> EmptyView(i18n("car_no_vehicle"), icon = AppIcons.CAR) {
                    AppButton(i18n("car_add_vehicle"), Modifier.width(160.dp)) { Router.push(Pages.BIND_VEHICLE) }
                    AppButton(i18n("car_shared_with_me"), variant = ButtonVariant.Text) { Router.push(Pages.GARAGE) }
                }
                else -> VehicleDashboard(graph, current, status, statusError, insets, header = { VehicleHeader(graph, garage, current) }) { attempt++ }
            }
        }
    }
}

/** 车辆名（点击切换车辆）+ 更多操作 */
@Composable
private fun VehicleHeader(graph: AppGraph, garage: GarageState, current: Vehicle) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope("car_header")
    val name = rememberOverlayAnchor()
    val me = rememberOverlayAnchor()
    val assistant = LocalAssistantAnchor.current
    val status by graph.vehicles.status.collectAsState()
    AppGuide(
        "car.header", ready = status != null,
        steps = listOfNotNull(
            GuideStep(name, i18n("car_guide_switch"), i18n("car_guide_switch_hint")),
            GuideStep(me, i18n("main_me"), i18n("car_guide_me_hint")),
            assistant?.let { GuideStep(it, i18n("common_assistant"), i18n("car_guide_assistant_hint")) },
        ),
        version = 2,
    )
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        MeAvatar(graph, Modifier.overlayAnchor(me).padding(end = 4.dp))
        Column(
            Modifier.weight(1f).overlayAnchor(name).throttleClick {
                scope.launch {
                    val cars = garage.vehicles.map { SheetAction(it.name, icon = AppIcons.CAR, description = it.model, selected = it.vin == current.vin) }
                    val i = overlay.actionSheet(cars + SheetAction(i18n("car_add_new_vehicle"), icon = AppIcons.ADD), i18n("car_switch_vehicle")) ?: return@launch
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
        AppIconButton(AppIcons.MORE, i18n("common_more")) {
            scope.launch {
                // 能不能发送和目的地接口用同一个判断
                val send = graph.carApi.destinationTarget() != null
                val actions = listOfNotNull(
                    SheetAction(i18n("car_send_destination"), icon = AppIcons.NAVIGATE).takeIf { send },
                    SheetAction(i18n("car_manage_vehicles"), icon = AppIcons.SETTINGS),
                    SheetAction(if (current.borrowed) i18n("car_return_vehicle") else i18n("car_remove_vehicle"), icon = AppIcons.LINK, destructive = true),
                )
                when (overlay.actionSheet(actions, Masker.vin(current.vin))?.let { if (send) it else it + 1 }) {
                    0 -> Router.push(Pages.PLACE_PICKER, mapOf("go" to 1))
                    1 -> Router.push(Pages.GARAGE)
                    2 -> unbindVehicle(overlay, current, graph.vehicles::unbind)
                }
            }
        }
    }
}
