package com.carai.app.ui.car

import com.carai.app.core.i18n.tr
import com.carai.app.uikit.window.readablePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.core.scan.ScanContent
import com.carai.app.ui.common.scanCode
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.theme.AppColors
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
            AppTopBar(tr("绑定车辆", "Add vehicle"), topInset)
            Column(Modifier.padding(readablePadding(top = 16.dp, bottom = 16.dp))) {
                AppCard(tr("车架号（VIN）", "VIN")) {
                    AppTextField(vin, { vin = it }, tr("17 位字母与数字", "17 letters and digits"), Modifier.fillMaxWidth(), maxLength = 17, trailing = {
                        AppIconButton(AppIcons.SCAN, tr("扫码填写", "Scan to fill in")) {
                            scope.launch { scanCode(graph, overlay)?.let { if (it is ScanContent.Vin) vin = it.raw else overlay.toast(tr("不是有效的车架号", "Not a valid VIN")) } }
                        }
                    })
                    HintText(tr("可在行驶证或前挡风玻璃左下角查看", "Find it on the registration card or at the lower left of the windshield") + if (graph.config.useMockApi) tr("\nMock 环境可用：LCARA100000000009", "\nFor mock data: LCARA100000000009") else "")
                    AppButton(tr("绑定", "Add"), Modifier.fillMaxWidth(), enabled = vin.length == 17, loading = submitting) {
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
