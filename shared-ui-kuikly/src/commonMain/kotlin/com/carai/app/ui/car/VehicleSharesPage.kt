package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.tr
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.vehicle.SaveShareUseCase
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.ShareRequest
import com.carai.app.domain.vehicle.ShareState
import com.carai.app.domain.vehicle.VehicleShare
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.rememberLeaveGuard
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.DateTimePickerSheet
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.Tag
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
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** 授权到什么时候 */
internal fun untilText(millis: Long) = if (millis == 0L) tr("长期有效", "No expiry") else tr("${DateTimes.formatMillis(millis, "yyyy-MM-dd HH:mm")} 到期", "Expires ${DateTimes.formatMillis(millis, "yyyy-MM-dd HH:mm")}")

internal fun permissionText(ids: List<String>) =
    SharePermission.entries.filter { it.id in ids }.joinToString(tr("、", ", ")) { it.label }.ifEmpty { tr("只能查看车况", "View status only") }

/** 用车授权：当前车授权给了谁。只有车主能看 */
@Page(Pages.VEHICLE_SHARES)
internal class VehicleSharesPage : AppPage() {
    @Composable
    override fun Content() {
        val garage by graph.vehicles.garage.collectAsState()
        val car = garage.current
        val scope = rememberSafeScope()
        val list = rememberResource(car?.vin) {
            val loaded = if (graph.vehicles.garage.value.loaded) AppResult.Success(graph.vehicles.garage.value) else graph.vehicles.refresh()
            loaded.flatMap { g -> g.current?.takeUnless { it.borrowed }?.let { graph.car.vehicleShareRepository.shares(it.vin) } ?: AppResult.Success(emptyList()) }
        }
        fun edit(id: String) = scope.launch {
            if (Router.pushForResult<Boolean>(Pages.VEHICLE_SHARE_EDIT, mapOf("vin" to car?.vin.orEmpty(), "id" to id)) == true) list.reload()
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("用车授权", "Shared access"), topInset)
            Box(Modifier.weight(1f)) {
                StateView(list.loadState, onRetry = list::reload) {
                    val items = list.value.orEmpty()
                    when {
                        car?.borrowed == true -> EmptyView(tr("这辆车是${car.ownerName}授权给你的，只有车主能再授权给别人", "${car.ownerName} shared this vehicle with you. Only the owner can share it with others."), icon = AppIcons.KEY)
                        items.isEmpty() -> EmptyView(tr("还没有授权给别人\n授权后，对方用自己的手机就能控车", "Not shared with anyone\nPeople you share with can control the vehicle from their own phones"), icon = AppIcons.KEY)
                        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(items, key = { it.id }) { ShareCard(it) { edit(it.id) } }
                        }
                    }
                }
            }
            if (car?.borrowed == false) BottomActionBar(bottomInset) { AppButton(tr("授权给别人", "Share access"), Modifier.fillMaxWidth(), icon = AppIcons.ADD) { edit("") } }
        }
    }

    @Composable
    private fun ShareCard(s: VehicleShare, onClick: () -> Unit) {
        AppCard(onClick = onClick) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    BodyText("${s.name}  ${s.phone}", maxLines = 1)
                    HintText(permissionText(s.permissions))
                    HintText(untilText(s.untilMillis))
                }
                Tag(
                    s.state.label,
                    color = when (s.state) {
                        ShareState.ACTIVE -> AppColors.success
                        ShareState.PENDING -> AppColors.warning
                        else -> AppColors.textSecondary
                    },
                )
            }
        }
    }
}

/** 新增 / 修改授权。参数：vin；id 可选，不传为新增。有改动时把 true 交回上一页 */
@Page(Pages.VEHICLE_SHARE_EDIT)
internal class VehicleShareEditPage : AppPage() {
    @Composable
    override fun Content() {
        val vin = params.optString("vin")
        val id = params.optString("id")
        val saved = rememberResource(id) {
            // 默认只给控车：位置和记录涉及隐私，由车主自己打开
            if (id.isEmpty()) AppResult.Success(VehicleShare("", permissions = listOf(SharePermission.CONTROL.id)))
            else graph.car.vehicleShareRepository.shares(vin).flatMap { l -> l.firstOrNull { it.id == id }?.let { AppResult.Success(it) } ?: AppResult.Failure(AppError.Validation(tr("这条授权已经移除了", "This access has already been removed"))) }
        }
        var dirty by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(if (id.isEmpty()) tr("授权给别人", "Share access") else tr("修改授权", "Edit access"), topInset, onBack = rememberLeaveGuard(dirty))
            StateView(saved.loadState, onRetry = saved::reload) {
                saved.value?.let { s -> Form(vin, s) { dirty = it } }
            }
        }
    }

    @Composable
    private fun Form(vin: String, initial: VehicleShare, onDirty: (Boolean) -> Unit) {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val isNew = initial.id.isEmpty()
        var draft by remember { mutableStateOf(initial) }
        var picking by remember { mutableStateOf(false) }
        fun set(s: VehicleShare) { draft = s; onDirty(s != initial) }

        /** 授权等于把车交给别人，和远程解锁一样要验证身份 */
        fun save() = scope.launch {
            val auth = graph.core.biometric.authenticateIfEnrolled(tr("验证身份以授权用车", "Verify your identity to share access"))
            if (auth is AppResult.Failure) { overlay.toast(auth.error.userMessage); return@launch }
            overlay.withLoading { graph.car.saveShare(vin, initial.id, ShareRequest(draft.name, draft.phone, draft.permissions, draft.untilMillis)) }
                .onSuccess { overlay.toast(if (isNew) tr("已发送邀请，等待对方接受", "Invitation sent") else tr("已保存，立即生效", "Saved. Takes effect now.")); Router.back(true) }
                .onFailure { overlay.toast(it.userMessage) }
        }

        fun revoke() = scope.launch {
            if (!overlay.confirm(tr("移除「${initial.name}」的授权？", "Remove access for “${initial.name}”?"), tr("移除后对方马上不能再控车", "They will lose control of the vehicle right away"), confirmText = tr("移除", "Remove"), destructive = true)) return@launch
            overlay.withLoading { graph.car.vehicleShareRepository.revoke(vin, initial.id) }.onSuccess { Router.back(true) }.onFailure { overlay.toast(it.userMessage) }
        }

        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                item(key = "who") {
                    if (isNew) AppCard(tr("授权给谁", "Share with")) {
                        AppTextField(draft.name, { set(draft.copy(name = it)) }, tr("称呼，如「小李」", "What to call them, e.g. Alex"), maxLength = SaveShareUseCase.MAX_NAME)
                        AppTextField(draft.phone, { set(draft.copy(phone = it)) }, tr("对方登录 App 用的手机号", "Phone number they sign in with"), maxLength = 11, keyboardType = KeyboardType.Number)
                    } else CellGroup { ListItem(initial.name, initial.phone, icon = AppIcons.USER) }
                }
                item(key = "permissions") {
                    CellGroup(tr("对方可以", "They can"), footer = tr("电量、续航和车门状态总是可以看。对方不能再授权给别人，也不能修改车辆资料。", "Battery, range and door status are always visible. They can't share access with others or edit the vehicle.")) {
                        SharePermission.entries.forEach { p ->
                            SwitchItem(p.label, p.id in draft.permissions, { on -> set(draft.copy(permissions = if (on) draft.permissions + p.id else draft.permissions - p.id)) }, description = p.description)
                        }
                    }
                }
                item(key = "until") {
                    CellGroup(tr("期限", "Duration")) {
                        SwitchItem(tr("长期有效", "No expiry"), draft.untilMillis == 0L, { on -> set(draft.copy(untilMillis = if (on) 0 else defaultUntil())) }, description = tr("借车时建议设置到期时间，到时自动收回", "Set an end time when lending your car, and access ends automatically"))
                        if (draft.untilMillis != 0L) ListItem(tr("到期时间", "End time"), DateTimes.formatMillis(draft.untilMillis, "yyyy-MM-dd HH:mm"), onClick = { picking = true })
                    }
                }
                if (!isNew) item(key = "revoke") { AppButton(tr("移除授权", "Remove access"), Modifier.fillMaxWidth(), variant = ButtonVariant.Danger) { revoke() } }
            }
            BottomActionBar(bottomInset) { AppButton(if (isNew) tr("发送邀请", "Send invitation") else tr("保存", "Save"), Modifier.fillMaxWidth(), enabled = draft != initial) { save() } }
        }

        val now = localTime(graph.clock.nowMillis())
        DateTimePickerSheet(
            picking, if (draft.untilMillis == 0L) now else localTime(draft.untilMillis), min = now, max = now.date.plus(1, DateTimeUnit.YEAR).atTime(23, 59),
            onDismiss = { picking = false }, title = tr("到期时间", "End time"), minuteStep = 30,
        ) { t -> picking = false; set(draft.copy(untilMillis = t.toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds())) }
    }

    /** 默认到明天这一天结束 */
    private fun defaultUntil(): Long {
        val tomorrow: LocalDate = localTime(graph.clock.nowMillis()).date.plus(1, DateTimeUnit.DAY)
        return LocalDateTime(tomorrow, LocalTime(23, 30)).toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
    }

    private fun localTime(millis: Long): LocalDateTime = DateTimes.fromMillis(millis).toLocalDateTime(TimeZone.currentSystemDefault())
}
