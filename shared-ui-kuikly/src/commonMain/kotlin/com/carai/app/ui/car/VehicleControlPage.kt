package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.AppResult
import com.carai.app.core.util.Formats
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Stepper
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 车辆控制：全部指令 + 空调温度 + 胎压。前置条件在路由表声明：登录、控车协议、已绑车 */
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
        val running by graph.vehicles.running.collectAsState()
        val control = rememberVehicleControl(graph)

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("车辆控制", topInset)
            val s = status
            StateView(if (s != null) LoadState.Content else load.loadState, onRetry = load::reload) {
                if (s == null) return@StateView
                var temperature by remember(s.acTargetCelsius) { mutableStateOf(s.acTargetCelsius) }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = (bottomInset + 16).dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { AppCard { VehicleControls(graph, s, allControls) } }
                    item {
                        AppCard("空调") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BodyText("目标温度", Modifier.weight(1f))
                                Stepper(temperature, { temperature = it }, min = 16.0, max = 32.0, step = 0.5, format = { Formats.temperature(it) })
                            }
                            AppButton(if (s.acOn) "应用温度" else "打开空调", Modifier.fillMaxWidth(), loading = ControlCommand.AC_ON in running) {
                                control(ControlCommand.AC_ON, temperature, false)
                            }
                        }
                    }
                    item { TireInfo(s) }
                }
            }
        }
    }
}
