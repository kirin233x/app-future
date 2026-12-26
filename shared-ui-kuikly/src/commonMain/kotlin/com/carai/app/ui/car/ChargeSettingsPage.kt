package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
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
import com.carai.app.uikit.components.AppSlider
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.TimePickerSheet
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
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private enum class ChargeTime(val title: String) { START(i18n("common_start_time")), END(i18n("common_end_time")) }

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
                .onSuccess { saved.update(vin to it); overlay.toast(i18n("car_saved_for_vehicle")) }
                .onFailure { overlay.toast(it.userMessage) }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("car_charging_settings"), topInset, onBack = rememberLeaveGuard(changed))
            Column(Modifier.weight(1f)) {
                StateView(saved.loadState, onRetry = saved::reload) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                        item(key = "limit") {
                            AppCard(i18n("car_charge_limit", draft.limitPercent), subtitle = i18n("car_charge_limit_hint")) {
                                AppSlider(
                                    draft.limitPercent.toFloat(), { draft = draft.copy(limitPercent = it.roundToInt()) }, Modifier.fillMaxWidth(),
                                    range = ChargeSettings.MIN_LIMIT.toFloat()..ChargeSettings.MAX_LIMIT.toFloat(), steps = 9,
                                    valueLabel = { "${it.roundToInt()}%" }, marks = (ChargeSettings.MIN_LIMIT..ChargeSettings.MAX_LIMIT step 10).map { "$it%" },
                                )
                            }
                        }
                        item(key = "schedule") {
                            CellGroup(i18n("car_scheduled_charging"), footer = i18n("car_schedule_hint")) {
                                SwitchItem(i18n("car_daily_schedule"), draft.scheduled, { draft = draft.copy(scheduled = it) }, description = i18n("car_daily_schedule_hint"))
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
                AppButton(i18n("common_save"), Modifier.fillMaxWidth(), enabled = changed) { save() }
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
