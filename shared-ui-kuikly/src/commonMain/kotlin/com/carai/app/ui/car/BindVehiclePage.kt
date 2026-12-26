package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.scan.ScanContent
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.scanCode
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 绑定车辆，同时是 VehicleRequired 的「前置条件页」：绑定成功后继续打开原目标页 */
@Page(Pages.BIND_VEHICLE)
internal class BindVehiclePage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        var vin by remember { mutableStateOf(params.optString("vin").take(17)) }
        var submitting by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("car_add_vehicle"), topInset)
            Column(Modifier.padding(readablePadding(top = 16.dp, bottom = 16.dp))) {
                AppCard(i18n("car_vin")) {
                    AppTextField(vin, { vin = it }, i18n("car_vin_format"), Modifier.fillMaxWidth(), maxLength = 17, trailing = {
                        AppIconButton(AppIcons.SCAN, i18n("car_scan_to_fill_in")) {
                            scope.launch { scanCode(graph, overlay)?.let { if (it is ScanContent.Vin) vin = it.raw else overlay.toast(i18n("car_invalid_vin")) } }
                        }
                    })
                    HintText(i18n("car_vin_hint") + if (graph.config.useMockApi) i18n("car_mock_vin_hint") else "")
                    AppButton(i18n("car_add"), Modifier.fillMaxWidth(), enabled = vin.length == 17, loading = submitting) {
                        scope.launch {
                            submitting = true
                            val r = graph.vehicles.bind(vin)
                            submitting = false
                            r.onSuccess { finishAndResume() }.onFailure { overlay.toast(it.userMessage) }
                        }
                    }
                }
            }
        }
    }
}
