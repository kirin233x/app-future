package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.carai.app.core.util.Formats
import com.carai.app.domain.ota.SoftwareUpdate
import com.carai.app.domain.ota.UpdateState
import com.carai.app.domain.ota.VehicleSoftware
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt

/** 系统升级：看新版本内容，下载，马上安装或预约安装。只有车主能用 */
@Page(Pages.SOFTWARE_UPDATE)
internal class SoftwareUpdatePage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val repo = graph.car.vehicleSoftwareRepository
        val soft = rememberResource { graph.vehicles.currentOwned().flatMap { repo.software(it.vin) } }
        var picking by remember { mutableStateOf(false) }

        // 下载、安装期间定时查进度；查询失败时保留旧进度，下次再查
        val update = soft.value?.update
        LaunchedEffect(update) {
            if (update?.state?.busy != true) return@LaunchedEffect
            while (true) {
                delay(POLL_MS)
                graph.vehicles.currentOwned().flatMap { repo.software(it.vin) }.onSuccess { soft.update(it) }
            }
        }

        fun change(done: String? = null, action: suspend (vin: String) -> AppResult<VehicleSoftware>) = scope.launch {
            overlay.withLoading { graph.vehicles.currentOwned().flatMap { action(it.vin) } }
                .onSuccess { soft.update(it); if (done != null) overlay.toast(done) }
                .onFailure { overlay.toast(it.userMessage) }
        }

        fun install(u: SoftwareUpdate, atMillis: Long) = scope.launch {
            val title = if (atMillis == 0L) tr("现在安装 ${u.version}？", "Install ${u.version} now?") else tr("在 ${timeText(atMillis)} 安装？", "Install at ${timeText(atMillis)}?")
            if (!overlay.confirm(title, tr("安装约需 ${u.installMinutes} 分钟，期间不能开车，也不能远程控车。请把车停在安全的地方，并确认车里没有人和宠物。", "Installation takes about ${u.installMinutes} min. You can't drive or control the vehicle during that time. Park somewhere safe and make sure no people or pets are inside."), confirmText = tr("安装", "Install"))) return@launch
            val auth = graph.core.biometric.authenticateIfEnrolled(tr("验证身份以安装车辆系统", "Verify your identity to install vehicle software"))
            if (auth is AppResult.Failure) {
                if (auth.error !is AppError.Cancelled) overlay.toast(auth.error.userMessage)
                return@launch
            }
            change(if (atMillis == 0L) null else tr("已预约", "Scheduled")) { repo.install(it, u.version, atMillis) }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("系统升级", "Software update"), topInset)
            Box(Modifier.weight(1f)) {
                StateView(soft.loadState, onRetry = soft::reload) {
                    val s = soft.value ?: return@StateView
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                        item(key = "current") {
                            AppCard(tr("当前版本 ${s.version}", "Current version ${s.version}"), subtitle = if (s.installedAtMillis > 0) tr("${DateTimes.formatMillis(s.installedAtMillis, "yyyy-MM-dd")} 安装", "Installed ${DateTimes.formatMillis(s.installedAtMillis, "yyyy-MM-dd")}") else null) {
                                if (s.update == null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                                    AppIcon(AppIcons.SUCCESS, size = AppDimens.iconM, tint = AppColors.success)
                                    BodyText(tr("已是最新版本", "Up to date"))
                                }
                            }
                        }
                        s.update?.let { u -> item(key = "update") { UpdateCard(u) } }
                        item(key = "auto") {
                            CellGroup(footer = tr("只在车辆停好、上锁并且电量足够时进行。", "Runs only when the vehicle is parked, locked and has enough charge.")) {
                                SwitchItem(tr("夜间自动升级", "Automatic overnight updates"), s.autoInstall, { on -> change { repo.setAutoInstall(it, on) } }, description = tr("有新版本时，凌晨自动下载并安装", "Download and install new versions overnight"))
                            }
                        }
                    }
                }
            }
            if (update != null && !update.state.busy) BottomActionBar(bottomInset) {
                Actions(
                    update, onDownload = { change { repo.download(it, update.version) } }, onInstall = { install(update, 0) },
                    onSchedule = { picking = true }, onCancel = { change(tr("已取消预约", "Schedule cancelled")) { repo.cancelSchedule(it) } },
                )
            }
        }

        if (update != null) {
            val now = DateTimes.fromMillis(graph.clock.nowMillis()).toLocalDateTime(TimeZone.currentSystemDefault())
            val night: LocalDateTime = now.date.plus(1, DateTimeUnit.DAY).atTime(NIGHT_HOUR, 0)
            DateTimePickerSheet(picking, night, min = now, max = now.date.plus(DAYS_AHEAD, DateTimeUnit.DAY).atTime(23, 59), onDismiss = { picking = false }, title = tr("什么时候安装", "When to install"), minuteStep = 10) { t ->
                picking = false
                install(update, t.toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds())
            }
        }
    }

    @Composable
    private fun UpdateCard(u: SoftwareUpdate) {
        AppCard(tr("新版本 ${u.version}", "New version ${u.version}"), subtitle = tr("${Formats.number(u.sizeMb / 1024.0, 1)} GB · 安装约 ${u.installMinutes} 分钟", "${Formats.number(u.sizeMb / 1024.0, 1)} GB · about ${u.installMinutes} min to install")) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                when (u.state) {
                    UpdateState.DOWNLOADING, UpdateState.INSTALLING -> {
                        val percent = (u.progress * 100).roundToInt().coerceIn(0, 100)
                        BodyText(if (u.state == UpdateState.DOWNLOADING) tr("正在下载，可以离开这个页面", "Downloading. You can leave this page.") else tr("正在安装，请不要开车", "Installing. Please don't drive."))
                        ProgressBar(percent / 100f, label = "$percent%")
                    }
                    UpdateState.SCHEDULED -> BodyText(tr("将在 ${timeText(u.scheduledAtMillis)} 安装", "Will install at ${timeText(u.scheduledAtMillis)}"))
                    UpdateState.FAILED -> BodyText(tr("上次升级没有成功：${u.message.ifEmpty { "请稍后重试" }}", "The last update failed: ${u.message.ifEmpty { "please try again later" }}"))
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
                AppButton(tr("预约安装", "Schedule"), Modifier.weight(1f), variant = ButtonVariant.Secondary, onClick = onSchedule)
                AppButton(tr("现在安装", "Install now"), Modifier.weight(1f), onClick = onInstall)
            }
            UpdateState.SCHEDULED -> AppButton(tr("取消预约", "Cancel schedule"), Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary, onClick = onCancel)
            else -> AppButton(if (u.state == UpdateState.FAILED) tr("重新下载", "Download again") else tr("下载", "Download"), Modifier.fillMaxWidth(), onClick = onDownload)
        }
    }

    private fun timeText(millis: Long) = DateTimes.formatMillis(millis, "MM-dd HH:mm")

    private companion object {
        const val POLL_MS = 3_000L
        const val NIGHT_HOUR = 2
        const val DAYS_AHEAD = 7
    }
}
