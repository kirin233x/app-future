package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.mask.Masker
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.ShareInvite
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleManager
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.OverlayController
import com.carai.app.uikit.components.PromptSpec
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 我的车辆：切换当前车、改名称和车牌、解绑 */
@Page(Pages.GARAGE)
internal class GaragePage : AppPage() {
    @Composable
    override fun Content() {
        val garage by graph.vehicles.garage.collectAsState()
        val load = rememberResource { graph.vehicles.refresh() }
        val invites = rememberResource { graph.car.vehicleShareRepository.invites() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("我的车辆", topInset)
            Box(Modifier.weight(1f)) {
                StateView(if (garage.loaded) LoadState.Content else load.loadState, onRetry = load::reload) {
                    val pending = invites.value.orEmpty()
                    if (garage.vehicles.isEmpty() && pending.isEmpty()) EmptyView("还没有绑定车辆", icon = AppIcons.CAR)
                    else LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                        items(pending, key = { "invite_${it.id}" }) { i -> InviteCard(graph, i) { invites.reload() } }
                        items(garage.vehicles, key = { it.vin }) { v -> VehicleCell(v, current = v.vin == garage.current?.vin) }
                    }
                }
            }
            BottomActionBar(bottomInset) { AppButton("绑定新车辆", Modifier.fillMaxWidth(), icon = AppIcons.ADD) { Router.push(Pages.BIND_VEHICLE) } }
        }
    }

    @Composable
    private fun VehicleCell(v: Vehicle, current: Boolean) {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        fun edit(spec: PromptSpec, save: suspend (String) -> AppResult<Vehicle>) = scope.launch {
            val text = overlay.prompt(spec) ?: return@launch
            overlay.withLoading { save(text) }.onSuccess { overlay.toast("已保存") }.onFailure { overlay.toast(it.userMessage) }
        }
        CellGroup("${v.model} · ${Masker.vin(v.vin)}") {
            if (v.borrowed) {
                ListItem(v.name, v.plate, icon = AppIcons.CAR, showArrow = false)
                ListItem("${v.ownerName}授权给你", untilText(v.accessUntilMillis), icon = AppIcons.KEY, showArrow = false)
            } else ListItem("名称", v.name, icon = AppIcons.CAR, onClick = {
                edit(PromptSpec("修改名称", initial = v.name, maxLength = VehicleManager.MAX_NAME, validate = VehicleManager::nameError)) { graph.vehicles.update(v.vin, name = it) }
            })
            if (!v.borrowed) ListItem("车牌", v.plate.ifEmpty { "未填写" }, icon = AppIcons.EDIT, onClick = {
                edit(PromptSpec("修改车牌", initial = v.plate, placeholder = "未上牌可留空", maxLength = 8, validate = VehicleManager::plateError, allowEmpty = true)) { graph.vehicles.update(v.vin, plate = it) }
            })
            if (current) ListItem("当前车辆", "首页和控车都用这辆", icon = AppIcons.CHECK, showArrow = false)
            else ListItem("设为当前车辆", icon = AppIcons.CHECK, onClick = { graph.vehicles.select(v.vin) })
            ListItem(if (v.borrowed) "归还车辆" else "解绑车辆", icon = AppIcons.LINK, danger = true, showArrow = false, onClick = { scope.launch { unbindVehicle(graph, overlay, v) } })
        }
    }
}

/** 别人发来的用车邀请 */
@Composable
private fun InviteCard(graph: AppGraph, i: ShareInvite, onDone: () -> Unit) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    AppCard("${i.ownerName}邀请你用车", subtitle = listOf(i.model, i.plate).filter { it.isNotEmpty() }.joinToString(" · ")) {
        HintText("你可以使用：${permissionText(i.permissions)}\n${untilText(i.untilMillis)}")
        Row(Modifier.padding(top = AppDimens.space3), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppButton("拒绝", Modifier.weight(1f), variant = ButtonVariant.Secondary, size = ButtonSize.Medium) {
                scope.launch { overlay.withLoading { graph.car.vehicleShareRepository.decline(i.id) }.onSuccess { onDone() }.onFailure { overlay.toast(it.userMessage) } }
            }
            AppButton("接受", Modifier.weight(1f), size = ButtonSize.Medium) {
                scope.launch { overlay.withLoading { graph.car.acceptInvite(i.id) }.onSuccess { overlay.toast("已添加「${it.name}」"); onDone() }.onFailure { overlay.toast(it.userMessage); onDone() } }
            }
        }
    }
}

/** 确认后解绑（被授权的车是归还）；爱车页和我的车辆共用 */
internal suspend fun unbindVehicle(graph: AppGraph, overlay: OverlayController, v: Vehicle) {
    val action = if (v.borrowed) "归还" else "解绑"
    val effect = if (v.borrowed) "归还后不能再控车，需要车主重新邀请" else "解绑后将无法远程控车，授权给别人的也会一起收回"
    if (!overlay.confirm("$action「${v.name}」？", effect, confirmText = action, destructive = true)) return
    overlay.withLoading { graph.vehicles.unbind(v.vin) }.onFailure { overlay.toast(it.userMessage) }
}
