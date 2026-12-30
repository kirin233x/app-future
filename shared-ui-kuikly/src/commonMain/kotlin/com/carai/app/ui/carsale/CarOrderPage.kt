package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberPageVisible
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.core.annotations.Page

/** 从链接、推送直接看整车订单：`carai://car_order?id=CO20261201`。不传 id 时打开最近一张在等的 */
@Page(Pages.CAR_ORDER)
internal class CarOrderPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val order = rememberResource(id) {
            if (id.isNotEmpty()) graph.carSale.orders.load(id)
            else graph.carSale.orders.refresh().flatMap { list ->
                list.firstOrNull { it.waiting }?.let { AppResult.Success(it) } ?: AppResult.Failure(AppError.Validation(i18n("car_sale_order_not_found")))
            }
        }
        // 去网页付了款再回来，状态已经变了
        val visible = rememberPageVisible()
        LaunchedEffect(visible) { if (visible && order.value != null) order.reload() }
        val loaded = order.value
        if (loaded != null) CarOrderView(loaded, topInset, bottomInset + 16f) { BackHeader(i18n("car_sale_order_title", loaded.modelName)) }
        else Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("car_sale_contract"), topInset)
            StateView(order.loadState, onRetry = order::reload) {}
        }
    }
}
