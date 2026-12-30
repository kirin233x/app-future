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
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.ui.common.LoginPrompt
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.OverlayController
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.KeepFresh
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 现在开的车：未登录 / 未绑车 / 加载失败 / 车况面板（见 [VehicleDashboard]）。
 * 车库由外面加载，[error] 是加载失败的原因；[header] 是顶栏，高度是 [headerHeight]；[notice] 是要插在控车上面的提醒
 */
@Composable
internal fun CarTab(graph: AppGraph, insets: MainInsets, error: AppError?, onRetry: () -> Unit, headerHeight: Dp, header: @Composable () -> Unit, notice: (@Composable () -> Unit)?) {
    val session by graph.sessionManager.state.collectAsState()
    val garage by graph.vehicles.garage.collectAsState()
    val status by graph.vehicles.status.collectAsState()
    val overlay = LocalOverlay.current
    var attempt by remember { mutableStateOf(0) }
    var statusError by remember(garage.current?.vin) { mutableStateOf<AppError?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var handled by remember { mutableStateOf(0) }
    // 切换车辆、首次加载、绑车后要有车况，刚取过的直接用；下拉和重试一定重新取
    val current = garage.current
    LaunchedEffect(current?.vin, attempt) {
        statusError = null
        val asked = attempt != handled
        handled = attempt
        if (current != null) (if (asked) graph.vehicles.refreshStatus() else graph.vehicles.freshenStatus(STATUS_FRESH_MS)).also { refreshing = false }.onFailure {
            statusError = it
            // 已有车况时保留旧数据，只提示；没有时由整页错误态提示
            if (graph.vehicles.status.value != null) overlay.showError(it)
        }
    }
    KeepFresh(STATUS_FRESH_MS, current?.vin) { if (graph.vehicles.status.value != null) graph.vehicles.freshenStatus(STATUS_FRESH_MS) }
    val refresh: () -> Unit = { refreshing = status != null; onRetry(); attempt++ }

    // 顶栏一直是同一个，盖在最上面；下面加载完换内容时它不重建，正好按在上面的手指不会丢。内容里只留出位置
    val space = @Composable { Box(Modifier.fillMaxWidth().height(headerHeight)) }
    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        // 顶部比页面亮一档，向下淡入页面底色
        Box(Modifier.fillMaxWidth().height(380.dp).background(Brush.verticalGradient(listOf(AppColors.cardBg, AppColors.pageBg))))
        // 有车时顶部由 VehicleDashboard 排：3D 画面要铺到状态栏下面
        val vehicleShown = session != null && garage.loaded && current != null
        Column(Modifier.fillMaxSize().padding(top = if (vehicleShown) 0.dp else insets.top.dp)) {
            if (!vehicleShown) space()
            when {
                session == null -> LoginPrompt(i18n("car_login_hint"))
                !garage.loaded -> StateView(error?.let { LoadState.Error(it) } ?: LoadState.Loading, onRetry = refresh, loading = { DashboardSkeleton() }) {}
                current == null -> EmptyView(i18n("car_no_vehicle"), icon = AppIcons.CAR) {
                    AppButton(i18n("car_add_vehicle"), Modifier.width(160.dp)) { Router.push(Pages.BIND_VEHICLE) }
                    AppButton(i18n("car_shared_with_me"), variant = ButtonVariant.Text) { Router.push(Pages.GARAGE) }
                }
                else -> VehicleDashboard(graph, current, status, statusError, insets, space, notice, refreshing, refresh)
            }
        }
        Box(Modifier.padding(top = insets.top.dp)) { header() }
    }
}

/** 车况多久静默更新一次。只在看着爱车页时更新，读的是服务端记录，不会唤醒车辆 */
private const val STATUS_FRESH_MS = 60_000L

/** 对这辆车的操作：设置目的地、管理、解绑 */
internal suspend fun showVehicleMenu(graph: AppGraph, overlay: OverlayController, current: Vehicle) {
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
