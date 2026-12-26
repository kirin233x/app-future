package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.tr
import com.carai.app.core.result.map
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.vehicle.ChargeSettings
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.endMinuteText
import com.carai.app.ui.common.minuteText
import com.carai.app.ui.common.minuteToTime
import com.carai.app.ui.common.rememberLeaveGuard
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.TimePickerSheet
import com.carai.app.uikit.components.AppSlider
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ChargeTime(val title: String) { START(tr("开始时间", "Start time")), END(tr("结束时间", "End time")) }

/** 充电设置：充电上限、预约充电。改完点保存才下发到车 */
@Page(Pages.CHARGE_SETTINGS)
internal class ChargeSettingsPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        // 连同车架号一起记住：保存时用的是读取时的那辆车
        val saved = rememberResource { graph.vehicles.chargeSettings().map { graph.vehicles.garage.value.current?.vin.orEmpty() to it } }
        var draft by remember(saved.value) { mutableStateOf(saved.value?.second ?: ChargeSettings()) }
        val changed = saved.value.let { it != null && it.second != draft }
        var editing by remember { mutableStateOf<ChargeTime?>(null) }

        fun save() = scope.launch {
            val (vin, _) = saved.value ?: return@launch
            overlay.withLoading { graph.vehicles.saveChargeSettings(vin, draft) }
                .onSuccess { saved.update(vin to it); overlay.toast(tr("已保存，车辆联网后生效", "Saved. Takes effect when the vehicle is online.")) }
                .onFailure { overlay.toast(it.userMessage) }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("充电设置", "Charging settings"), topInset, onBack = rememberLeaveGuard(changed))
            Column(Modifier.weight(1f)) {
                StateView(saved.loadState, onRetry = saved::reload) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                        item(key = "limit") {
                            AppCard(tr("充电上限 ${draft.limitPercent}%", "Charge limit ${draft.limitPercent}%"), subtitle = tr("日常用车不必每次充满，长途出行前再调到 100%", "A full charge isn't needed every day. Set it to 100% before a long trip.")) {
                                AppSlider(
                                    draft.limitPercent.toFloat(), { draft = draft.copy(limitPercent = it.roundToInt()) }, Modifier.fillMaxWidth(),
                                    range = ChargeSettings.MIN_LIMIT.toFloat()..ChargeSettings.MAX_LIMIT.toFloat(), steps = 9,
                                    valueLabel = { "${it.roundToInt()}%" }, marks = (ChargeSettings.MIN_LIMIT..ChargeSettings.MAX_LIMIT step 10).map { "$it%" },
                                )
                            }
                        }
                        item(key = "schedule") {
                            CellGroup(tr("预约充电", "Scheduled charging"), footer = tr("插上充电枪后，到开始时间才充电；到结束时间或充到上限时停止。", "Once plugged in, charging waits for the start time and stops at the end time or the charge limit.")) {
                                SwitchItem(tr("每天按时段充电", "Charge on a daily schedule"), draft.scheduled, { draft = draft.copy(scheduled = it) }, description = tr("适合用夜间的低价电", "Good for cheaper overnight rates"))
                                if (draft.scheduled) {
                                    ListItem(ChargeTime.START.title, minuteText(draft.startMinute), onClick = { editing = ChargeTime.START })
                                    ListItem(ChargeTime.END.title, endMinuteText(draft.startMinute, draft.endMinute), onClick = { editing = ChargeTime.END })
                                }
                            }
                        }
                    }
                }
            }
            BottomActionBar(bottomInset) {
                AppButton(tr("保存", "Save"), Modifier.fillMaxWidth(), enabled = changed) { save() }
            }
        }
        val field = editing
        TimePickerSheet(
            field != null, minuteToTime(if (field == ChargeTime.END) draft.endMinute else draft.startMinute), onDismiss = { editing = null },
            title = (field ?: ChargeTime.START).title, minuteStep = 15,
        ) { t ->
            val minute = t.hour * 60 + t.minute
            draft = if (field == ChargeTime.END) draft.copy(endMinute = minute) else draft.copy(startMinute = minute)
            editing = null
        }
    }
}
