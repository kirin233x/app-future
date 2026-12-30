package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.time.DateTimes
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.util.LightStatusBar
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
        val orders = graph.carSale.orders
        // 本地已经有的直接显示，下拉才重新请求
        var fresh by remember { mutableStateOf(false) }
        val order = rememberResource(id) {
            val force = fresh
            fresh = true
            if (id.isNotEmpty()) orders.find(id)?.takeIf { !force }?.let { AppResult.Success(it) } ?: orders.load(id)
            else (if (force) orders.refresh() else orders.ensure()).flatMap { list ->
                list.firstOrNull { it.waiting }?.let { AppResult.Success(it) } ?: AppResult.Failure(AppError.Validation(i18n("car_sale_order_not_found")))
            }
        }
        LightStatusBar(order.value != null)
        // 打开过付款、合同网页再回来，状态可能变了
        var left by remember { mutableStateOf(false) }
        val visible = rememberPageVisible()
        LaunchedEffect(visible) { if (visible && left) { left = false; order.reload() } }
        val loaded = order.value
        if (loaded != null) CarOrderView(loaded, loaded.daysLeft(DateTimes.today(clock = graph.core.clock)), topInset, bottomInset, order.refreshing, order::reload, onLeave = { left = true; orders.expire() }) {
            BackHeader { AppIconButton(AppIcons.SHARE, i18n("car_sale_share_order"), tint = AppColors.textPrimary) { Router.push(Pages.CAR_ORDER_SHARE, mapOf("id" to loaded.id)) } }
        }
        else Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("car_sale_order_title"), topInset)
            StateView(order.loadState, onRetry = order::reload) {}
        }
    }
}
