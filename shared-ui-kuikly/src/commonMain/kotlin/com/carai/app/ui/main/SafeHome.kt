package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.AppGraph
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired
import com.carai.app.ui.car.ControlSheet
import com.carai.app.ui.common.UpdatePrompt
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.ExceptionType
import com.carai.app.uikit.components.ExceptionView
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

/** 连续几次打不开时的最小首页：不加载任何业务内容，只留控车、反馈和恢复。新版本的强制升级照常提示 */
@Composable
internal fun SafeHome(graph: AppGraph, topInset: Float, bottomInset: Float) {
    UpdatePrompt(graph)
    var controls by remember { mutableStateOf(false) }
    ControlSheet(graph, controls) { controls = false }
    Column(
        Modifier.fillMaxSize().background(AppColors.pageBg).padding(top = topInset.dp, bottom = bottomInset.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ExceptionView(
            ExceptionType.MAINTENANCE, title = i18n("main_safe_title"), description = i18n("main_safe_hint"),
            actionText = i18n("main_safe_exit"), onAction = graph.core.startup::exitSafeMode, fillPage = false,
        )
        Column(Modifier.widthIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppButton(i18n("car_vehicle_controls"), variant = ButtonVariant.Secondary) {
                if (Router.ensure(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)) controls = true
            }
            AppButton(i18n("common_feedback"), variant = ButtonVariant.Text) { Router.push(Pages.FEEDBACK) }
        }
    }
}
