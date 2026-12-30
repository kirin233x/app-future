package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.contract.ShowCurrentCar
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.core.annotations.Page

/**
 * 车辆链接的中转页：`carai://car?vin=…`，切到那辆车后回到爱车页。不传 vin 时看当前的车。
 * 只能切到自己车库里的车；不是自己的停在这里说明，不会切换
 */
@Page(Pages.CAR)
internal class CarLinkPage : AppPage() {
    @Composable
    override fun Content() {
        val vin = params.optString("vin").trim()
        var attempt by remember { mutableStateOf(0) }
        var error by remember { mutableStateOf<AppError?>(null) }
        var missing by remember { mutableStateOf(false) }
        LaunchedEffect(attempt) {
            error = null
            // 刚授权、刚绑定的车本地还没有，每次都重新拉
            graph.vehicles.refresh().onSuccess { garage ->
                if (vin.isNotEmpty() && garage.vehicles.none { it.vin.equals(vin, ignoreCase = true) }) { missing = true; return@onSuccess }
                garage.vehicles.firstOrNull { it.vin.equals(vin, ignoreCase = true) }?.let { graph.vehicles.select(it.vin) }
                graph.core.events.post(ShowCurrentCar)
                Router.toMain("car")
            }.onFailure { error = it }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("main_car"), topInset)
            if (missing) EmptyView(i18n("car_home_not_yours"), icon = AppIcons.CAR)
            else StateView(error?.let { LoadState.Error(it) } ?: LoadState.Loading, onRetry = { attempt++ }) {}
        }
    }
}
