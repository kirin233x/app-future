package com.carai.app.ui.car

import com.carai.app.core.i18n.tr
import com.carai.app.uikit.window.readablePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.AppResult
import com.carai.app.core.util.Formats
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.VehicleStatus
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
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.material3.Text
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
            AppTopBar(tr("车辆控制", "Vehicle controls"), topInset) { AppIconButton(AppIcons.HISTORY, tr("控车记录", "Control history")) { Router.push(Pages.CONTROL_RECORDS) } }
            val s = status
            StateView(if (s != null) LoadState.Content else load.loadState, onRetry = load::reload, loading = { DashboardSkeleton() }) {
                if (s == null) return@StateView
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.gap),
                ) {
                    item(key = "controls") {
                        AppCard {
                            CarSideArt(Modifier.fillMaxWidth().padding(horizontal = AppDimens.space5, vertical = AppDimens.space2), lightsOn = !s.locked)
                            VehicleControls(graph, s, allControls)
                        }
                    }
                    item(key = "climate") { ClimateCard(s) }
                    val vehicle = garage.current
                    if (vehicle != null) {
                        val comfort = comfortControls(vehicle)
                        if (comfort.isNotEmpty()) item(key = "comfort") { AppCard(tr("加热与除霜", "Heating and defrost")) { VehicleControls(graph, s, comfort) } }
                        item(key = "modes") { VehicleModes(graph, vehicle, s) }
                    }
                    item(key = "tires") { TireInfo(s) }
                }
            }
        }
    }

    /** 空调：先调目标温度，再下发（避免每按一下就发一条指令） */
    @Composable
    private fun ClimateCard(s: VehicleStatus) {
        val running by graph.vehicles.running.collectAsState()
        val control = rememberVehicleControl(graph)
        var target by remember(s.acTargetCelsius) { mutableStateOf(s.acTargetCelsius) }
        AppCard(tr("空调", "Climate"), subtitle = tr("车内 ${Formats.temperature(s.cabinCelsius)}", "Cabin ${Formats.temperature(s.cabinCelsius)}")) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                AppIconButton(AppIcons.MINUS, tr("降低温度", "Lower temperature"), variant = ButtonVariant.Secondary, enabled = target > MIN_TEMP) { target = (target - TEMP_STEP).coerceAtLeast(MIN_TEMP) }
                GaugeProgress(
                    target.toFloat(), min = MIN_TEMP.toFloat(), max = MAX_TEMP.toFloat(), size = 168.dp, ticks = 8,
                    brush = Brush.horizontalGradient(listOf(Color(0xFF3B82F6), Color(0xFF22B8A6), Color(0xFFF59E0B), Color(0xFFEF5350))),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Formats.temperature(target), style = TextStyle(fontSize = AppFonts.display, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
                        HintText(if (s.acOn) tr("运行中", "On") else tr("已关闭", "Off"))
                    }
                }
                AppIconButton(AppIcons.ADD, tr("升高温度", "Raise temperature"), variant = ButtonVariant.Secondary, enabled = target < MAX_TEMP) { target = (target + TEMP_STEP).coerceAtMost(MAX_TEMP) }
            }
            Row(Modifier.fillMaxWidth().padding(top = AppDimens.space3), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                if (s.acOn) AppButton(tr("关闭", "Turn off"), Modifier.weight(1f), variant = ButtonVariant.Secondary, loading = ControlCommand.AC_OFF in running) { control(ControlCommand.AC_OFF, null) }
                AppButton(
                    if (s.acOn) tr("应用温度", "Apply temperature") else tr("打开空调", "Turn on climate"), Modifier.weight(1f), icon = AppIcons.AC,
                    enabled = !s.acOn || target != s.acTargetCelsius, loading = ControlCommand.AC_ON in running,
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
