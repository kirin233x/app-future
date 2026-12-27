package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppResult
import com.carai.app.core.util.Formats
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.Freshness
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.VehicleAbility
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.freshness
import com.carai.app.domain.vehicle.reportedAt
import com.carai.app.domain.vehicle.supports
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.GaugeProgress
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 车辆控制：车辆状态 + 全部指令 + 空调 + 胎压。前置条件在路由表声明：登录、控车协议、已绑车 */
@Page(Pages.VEHICLE_CONTROL)
internal class VehicleControlPage : AppPage() {
    @Composable
    override fun Content() {
        // deeplink 直达时车库可能还没加载
        val load = rememberResource {
            val garage = graph.vehicles.garage.value
            when (val r = if (garage.loaded) AppResult.Success(garage) else graph.vehicles.refresh()) {
                is AppResult.Failure -> r
                is AppResult.Success -> graph.vehicles.refreshStatus()
            }
        }
        val status by graph.vehicles.status.collectAsState()
        val garage by graph.vehicles.garage.collectAsState()
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("car_vehicle_controls"), topInset) { AppIconButton(AppIcons.HISTORY, i18n("car_control_history")) { Router.push(Pages.CONTROL_RECORDS) } }
            val s = status
            val now = rememberNow(graph)
            StateView(if (s != null) LoadState.Content else load.loadState, onRetry = load::reload, loading = { DashboardSkeleton() }) {
                if (s == null) return@StateView
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.gap),
                ) {
                    item(key = "controls") {
                        AppCard {
                            CarSideArt(Modifier.fillMaxWidth().padding(horizontal = AppDimens.space5, vertical = AppDimens.space2), lightsOn = !s.locked && s.freshness(StatusPart.DOORS, now) == Freshness.LIVE)
                            garage.current?.let { VehicleControls(graph, s, allControls(it), now) }
                            if (s.driving && s.freshness(StatusPart.MOTION, now) == Freshness.LIVE) HintText(i18n("car_driving_hint"))
                        }
                    }
                    val vehicle = garage.current
                    if (vehicle != null) {
                        if (vehicle.supports(VehicleAbility.CLIMATE)) item(key = "climate") { ClimateCard(s, now) }
                        val comfort = comfortControls(vehicle)
                        if (comfort.isNotEmpty()) item(key = "comfort") { AppCard(i18n("car_heating_and_defrost")) { VehicleControls(graph, s, comfort, now) } }
                        item(key = "modes") { VehicleModes(graph, vehicle, s, now) }
                    }
                    item(key = "tires") { TireInfo(s, now) }
                }
            }
        }
    }

    /** 空调：先调目标温度，再下发（避免每按一下就发一条指令） */
    @Composable
    private fun ClimateCard(s: VehicleStatus, now: Long) {
        val running = runningCommands(graph, s.vin)
        val control = rememberVehicleControl(graph)
        var target by remember(s.acTargetCelsius) { mutableStateOf(s.acTargetCelsius) }
        val live = s.freshness(StatusPart.CLIMATE, now) == Freshness.LIVE
        val cabin = i18n("car_cabin_at", Formats.temperature(s.cabinCelsius))
        AppCard(i18n("car_climate"), subtitle = if (live) cabin else if (s.reportedAt(StatusPart.CLIMATE) != null) withTime(cabin, s, StatusPart.CLIMATE) else null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                AppIconButton(AppIcons.MINUS, i18n("car_lower_temperature"), variant = ButtonVariant.Secondary, enabled = target > MIN_TEMP) { target = (target - TEMP_STEP).coerceAtLeast(MIN_TEMP) }
                GaugeProgress(
                    target.toFloat(), min = MIN_TEMP.toFloat(), max = MAX_TEMP.toFloat(), size = 168.dp, ticks = 8,
                    brush = Brush.horizontalGradient(listOf(Color(0xFF3B82F6), Color(0xFF22B8A6), Color(0xFFF59E0B), Color(0xFFEF5350))),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Formats.temperature(target), style = TextStyle(fontSize = AppFonts.display, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
                        HintText(if (!live) i18n("car_unknown") else if (s.acOn) i18n("car_on") else i18n("car_off"))
                    }
                }
                AppIconButton(AppIcons.ADD, i18n("car_raise_temperature"), variant = ButtonVariant.Secondary, enabled = target < MAX_TEMP) { target = (target + TEMP_STEP).coerceAtMost(MAX_TEMP) }
            }
            Row(Modifier.fillMaxWidth().padding(top = AppDimens.space3), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                // 不确定时两个都给，由用户选
                if (s.acOn || !live) AppButton(i18n("car_turn_off"), Modifier.weight(1f), variant = ButtonVariant.Secondary, loading = ControlCommand.AC_OFF in running) { control(ControlCommand.AC_OFF, null) }
                AppButton(
                    if (s.acOn && live) i18n("car_apply_temperature") else i18n("car_turn_on_climate"), Modifier.weight(1f), icon = AppIcons.AC,
                    enabled = !live || !s.acOn || target != s.acTargetCelsius, loading = ControlCommand.AC_ON in running,
                ) { control(ControlCommand.AC_ON, target) }
            }
        }
    }

    private companion object {
        const val MIN_TEMP = 16.0
        const val MAX_TEMP = 32.0
        const val TEMP_STEP = 0.5
    }
}
