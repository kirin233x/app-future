package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppResult
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.VehicleAbility
import com.carai.app.domain.vehicle.supports
import com.carai.app.ui.common.rememberNow
import com.carai.app.uikit.components.AppBottomSheet
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier

/** 只有控车按钮和空调的面板，给安全模式用：那时爱车页不加载 */
@Composable
internal fun ControlSheet(graph: AppGraph, visible: Boolean, onDismiss: () -> Unit) {
    AppBottomSheet(visible, onDismiss, title = i18n("car_vehicle_controls")) {
        val load = rememberResource {
            val garage = graph.vehicles.garage.value
            when (val r = if (garage.loaded) AppResult.Success(garage) else graph.vehicles.refresh()) {
                is AppResult.Failure -> r
                is AppResult.Success -> graph.vehicles.refreshStatus()
            }
        }
        val status by graph.vehicles.status.collectAsState()
        val garage by graph.vehicles.garage.collectAsState()
        val now = rememberNow(graph)
        val s = status
        val vehicle = garage.current
        StateView(if (s != null && vehicle != null) LoadState.Content else load.loadState, onRetry = load::reload) {
            if (s != null && vehicle != null) LazyColumn(
                Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = AppDimens.pagePadding, end = AppDimens.pagePadding, bottom = AppDimens.space5),
                verticalArrangement = Arrangement.spacedBy(AppDimens.space5),
            ) {
                item { VehicleControls(graph, s, vehicleControls(vehicle), now) }
                if (vehicle.supports(VehicleAbility.CLIMATE)) item { ClimatePanel(graph, s, now) }
            }
        }
    }
}
