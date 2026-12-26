package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.tr
import com.carai.app.core.mask.Masker
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.vehicle.GarageViewModel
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
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.rememberViewModel
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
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
        val vm = rememberViewModel { scope -> graph.car.garageViewModel(scope) }
        val garage by vm.garage.collectAsState()
        val state by vm.state.collectAsState()
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("我的车辆", "My vehicles"), topInset)
            Box(Modifier.weight(1f)) {
                StateView(LoadState.of(garage.takeIf { it.loaded }, state.error), onRetry = vm::load) {
                    if (garage.vehicles.isEmpty() && state.invites.isEmpty()) EmptyView(tr("还没有绑定车辆", "No vehicle yet"), icon = AppIcons.CAR)
                    else LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                        items(state.invites, key = { "invite_${it.id}" }) { InviteCard(vm, it) }
                        items(garage.vehicles, key = { it.vin }) { v -> VehicleCell(vm, v, current = v.vin == garage.current?.vin) }
                    }
                }
            }
            BottomActionBar(bottomInset) { AppButton(tr("绑定新车辆", "Add a vehicle"), Modifier.fillMaxWidth(), icon = AppIcons.ADD) { Router.push(Pages.BIND_VEHICLE) } }
        }
    }

    @Composable
    private fun VehicleCell(vm: GarageViewModel, v: Vehicle, current: Boolean) {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        fun edit(spec: PromptSpec, save: suspend (String) -> AppResult<Vehicle>) = scope.launch {
            val text = overlay.prompt(spec) ?: return@launch
            overlay.withLoading { save(text) }.onSuccess { overlay.toast(tr("已保存", "Saved")) }.onFailure { overlay.toast(it.userMessage) }
        }
        CellGroup("${v.model} · ${Masker.vin(v.vin)}") {
            if (v.borrowed) {
                ListItem(v.name, v.plate, icon = AppIcons.CAR, showArrow = false)
                ListItem(tr("${v.ownerName}授权给你", "Shared by ${v.ownerName}"), untilText(v.accessUntilMillis), icon = AppIcons.KEY, showArrow = false)
            } else ListItem(tr("名称", "Name"), v.name, icon = AppIcons.CAR, onClick = {
                edit(PromptSpec(tr("修改名称", "Edit name"), initial = v.name, maxLength = VehicleManager.MAX_NAME, validate = VehicleManager::nameError)) { vm.rename(v.vin, it) }
            })
            if (!v.borrowed) ListItem(tr("车牌", "License plate"), v.plate.ifEmpty { tr("未填写", "Not set") }, icon = AppIcons.EDIT, onClick = {
                edit(PromptSpec(tr("修改车牌", "Edit license plate"), initial = v.plate, placeholder = tr("未上牌可留空", "Leave empty if not registered yet"), maxLength = 8, validate = VehicleManager::plateError, allowEmpty = true)) { vm.changePlate(v.vin, it) }
            })
            if (current) ListItem(tr("当前车辆", "Current"), tr("首页和控车都用这辆", "Home and controls"), icon = AppIcons.CHECK, showArrow = false)
            else ListItem(tr("设为当前车辆", "Set as current vehicle"), icon = AppIcons.CHECK, onClick = { vm.select(v.vin) })
            ListItem(if (v.borrowed) tr("归还车辆", "Return vehicle") else tr("解绑车辆", "Remove vehicle"), icon = AppIcons.LINK, danger = true, showArrow = false, onClick = { scope.launch { unbindVehicle(overlay, v, vm::unbind) } })
        }
    }
}

/** 别人发来的用车邀请 */
@Composable
private fun InviteCard(vm: GarageViewModel, i: ShareInvite) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    AppCard(tr("${i.ownerName}邀请你用车", "${i.ownerName} invited you to use a vehicle"), subtitle = listOf(i.model, i.plate).filter { it.isNotEmpty() }.joinToString(" · ")) {
        HintText(tr("你可以使用：${permissionText(i.permissions)}\n${untilText(i.untilMillis)}", "You can use: ${permissionText(i.permissions)}\n${untilText(i.untilMillis)}"))
        Row(Modifier.padding(top = AppDimens.space3), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppButton(tr("拒绝", "Decline"), Modifier.weight(1f), variant = ButtonVariant.Secondary, size = ButtonSize.Medium) {
                scope.launch { overlay.withLoading { vm.decline(i) }.onFailure { overlay.toast(it.userMessage) } }
            }
            AppButton(tr("接受", "Accept"), Modifier.weight(1f), size = ButtonSize.Medium) {
                scope.launch { overlay.withLoading { vm.accept(i) }.onSuccess { overlay.toast(tr("已添加「${it.name}」", "Added “${it.name}”")) }.onFailure { overlay.toast(it.userMessage) } }
            }
        }
    }
}

/** 确认后解绑（被授权的车是归还）；爱车页和我的车辆共用 */
internal suspend fun unbindVehicle(overlay: OverlayController, v: Vehicle, unbind: suspend (vin: String) -> AppResult<Boolean>) {
    val action = if (v.borrowed) tr("归还", "Return") else tr("解绑", "Remove")
    val effect = if (v.borrowed) tr("归还后不能再控车，需要车主重新邀请", "You will no longer be able to control it unless the owner invites you again") else tr("解绑后将无法远程控车，授权给别人的也会一起收回", "You will no longer be able to control it, and access you shared will be revoked")
    if (!overlay.confirm(tr("$action「${v.name}」？", "$action “${v.name}”?"), effect, confirmText = action, destructive = true)) return
    overlay.withLoading { unbind(v.vin) }.onFailure { overlay.toast(it.userMessage) }
}
