package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrElse
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.ota.InstallPlan
import com.carai.app.domain.ota.SoftwareUpdate
import com.carai.app.domain.ota.UpdateState
import com.carai.app.domain.ota.VehicleSoftware
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.approve
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.DateTimePickerSheet
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.ProgressBar
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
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
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** 系统升级：看新版本内容，下载，马上安装或预约安装。只有车主能用 */
@Page(Pages.SOFTWARE_UPDATE)
internal class SoftwareUpdatePage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val software = graph.car.software
        val garage by graph.vehicles.garage.collectAsState()
        // 换了车就重新加载；下面的操作都带上它，只作用于页面上显示的这辆
        val vin = garage.current?.vin.orEmpty()
        val soft = rememberResource(vin) { software.current() }
        var picking by remember { mutableStateOf(false) }

        // 下载、安装期间定时查进度；查询失败时保留旧进度，下次再查
        val update = soft.value?.update
        LaunchedEffect(soft, update) {
            if (update?.state?.busy != true) return@LaunchedEffect
            while (true) {
                delay(POLL_MS)
                software.current().onSuccess { soft.update(it) }
            }
        }

        fun change(done: String? = null, action: suspend () -> AppResult<VehicleSoftware>) = scope.launch {
            overlay.withLoading { action() }
                .onSuccess { soft.update(it); if (done != null) overlay.toast(done) }
                .onFailure { overlay.toast(it.userMessage) }
        }

        fun install(plan: InstallPlan, title: String, warning: String, done: String?) = scope.launch {
            val order = software.order(vin, plan).getOrElse { overlay.toast(it.userMessage); return@launch }
            val approval = overlay.approve(graph, order, title, warning, i18n("car_verify_to_install"), confirmText = if (plan is InstallPlan.Once) i18n("car_install") else i18n("car_turn_on")) ?: return@launch
            change(done) { software.install(order, approval) }
        }

        fun installNow(u: SoftwareUpdate) = install(InstallPlan.Once(u.version), i18n("car_confirm_install_now", u.version), i18n("car_install_warning", u.installMinutes), done = null)

        fun installAt(u: SoftwareUpdate, atMillis: Long) =
            install(InstallPlan.Once(u.version, atMillis), i18n("car_confirm_install_at", timeText(atMillis)), i18n("car_install_warning", u.installMinutes), i18n("car_scheduled"))

        fun setAutoInstall(on: Boolean) {
            if (on) install(InstallPlan.EveryNight, i18n("car_confirm_auto_update"), i18n("car_auto_update_warning"), done = null)
            else change { software.turnOffAutoInstall(vin) }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("car_software_update"), topInset)
            Box(Modifier.weight(1f)) {
                StateView(soft.loadState, onRetry = soft::reload) {
                    val s = soft.value ?: return@StateView
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                        item(key = "current") {
                            AppCard(i18n("car_current_version", s.version), subtitle = if (s.installedAtMillis > 0) i18n("car_installed_on", DateTimes.formatMillis(s.installedAtMillis, "yyyy-MM-dd")) else null) {
                                if (s.update == null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                                    AppIcon(AppIcons.SUCCESS, size = AppDimens.iconM, tint = AppColors.success)
                                    BodyText(i18n("car_up_to_date"))
                                }
                            }
                        }
                        s.update?.let { u -> item(key = "update") { UpdateCard(u) } }
                        item(key = "auto") {
                            CellGroup(footer = i18n("car_update_conditions")) {
                                SwitchItem(i18n("car_auto_update"), s.autoInstall, ::setAutoInstall, description = i18n("car_auto_update_hint"))
                            }
                        }
                    }
                }
            }
            if (update != null && !update.state.busy) BottomActionBar(bottomInset) {
                Actions(
                    update, onDownload = { change { software.download(vin, update.version) } }, onInstall = { installNow(update) },
                    onSchedule = { picking = true }, onCancel = { change(i18n("car_schedule_cancelled")) { software.cancelSchedule(vin) } },
                )
            }
        }

        if (update != null) {
            val now = DateTimes.fromMillis(graph.clock.nowMillis()).toLocalDateTime(TimeZone.currentSystemDefault())
            val night: LocalDateTime = now.date.plus(1, DateTimeUnit.DAY).atTime(NIGHT_HOUR, 0)
            DateTimePickerSheet(picking, night, min = now, max = now.date.plus(DAYS_AHEAD, DateTimeUnit.DAY).atTime(23, 59), onDismiss = { picking = false }, title = i18n("car_when_to_install"), minuteStep = 10) { t ->
                picking = false
                installAt(update, t.toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds())
            }
        }
    }

    @Composable
    private fun UpdateCard(u: SoftwareUpdate) {
        AppCard(i18n("car_new_version", u.version), subtitle = i18n("car_update_size", Formats.number(u.sizeMb / 1024.0, 1), u.installMinutes)) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                when (u.state) {
                    UpdateState.DOWNLOADING, UpdateState.INSTALLING -> {
                        val percent = (u.progress * 100).roundToInt().coerceIn(0, 100)
                        BodyText(if (u.state == UpdateState.DOWNLOADING) i18n("car_downloading") else i18n("car_installing"))
                        ProgressBar(percent / 100f, label = "$percent%")
                    }
                    UpdateState.SCHEDULED -> BodyText(i18n("car_will_install_at", timeText(u.scheduledAtMillis)))
                    UpdateState.FAILED -> BodyText(i18n("car_last_update_failed", u.message.ifEmpty { i18n("car_try_later") }))
                    else -> Unit
                }
                u.notes.forEach { HintText("· $it") }
            }
        }
    }

    @Composable
    private fun Actions(u: SoftwareUpdate, onDownload: () -> Unit, onInstall: () -> Unit, onSchedule: () -> Unit, onCancel: () -> Unit) {
        when (u.state) {
            UpdateState.READY -> Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                AppButton(i18n("car_schedule"), Modifier.weight(1f), variant = ButtonVariant.Secondary, onClick = onSchedule)
                AppButton(i18n("car_install_now"), Modifier.weight(1f), onClick = onInstall)
            }
            UpdateState.SCHEDULED -> AppButton(i18n("car_cancel_schedule"), Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary, onClick = onCancel)
            else -> AppButton(if (u.state == UpdateState.FAILED) i18n("car_download_again") else i18n("car_download"), Modifier.fillMaxWidth(), onClick = onDownload)
        }
    }

    private fun timeText(millis: Long) = DateTimes.formatMillis(millis, "MM-dd HH:mm")

    private companion object {
        const val POLL_MS = 3_000L
        const val NIGHT_HOUR = 2
        const val DAYS_AHEAD = 7
    }
}
