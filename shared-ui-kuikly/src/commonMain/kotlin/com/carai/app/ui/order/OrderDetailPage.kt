package com.carai.app.ui.order

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.order.Order
import com.carai.app.domain.order.OrderChanged
import com.carai.app.domain.order.OrderStatus
import com.carai.app.ui.common.TitleText
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.components.DescriptionItem
import com.carai.app.uikit.components.Descriptions

/** 订单详情。参数：id */
@Page(Pages.ORDER_DETAIL)
internal class OrderDetailPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val order = rememberResource(id) { graph.mall.orderRepository.order(id) }
        var cancelling by remember { mutableStateOf(false) }
        var confirming by remember { mutableStateOf(false) }
        LaunchedEffect(id) { graph.core.events.events<OrderChanged>().collect { if (it.order.id == id) order.reload() } }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("订单详情", topInset)
            Box(Modifier.weight(1f)) {
                StateView(order.loadState, onRetry = order::reload) { order.value?.let { OrderInfo(it) } }
            }
            val o = order.value
            if (o?.status == OrderStatus.UNPAID) BottomActionBar(bottomInset) {
                AppButton("取消订单", Modifier.weight(1f), variant = ButtonVariant.Secondary, loading = cancelling) {
                    scope.launch {
                        if (!overlay.confirm("取消订单？", "取消后需要重新下单", confirmText = "取消订单", cancelText = "再想想")) return@launch
                        cancelling = true
                        graph.mall.cancelOrder(o).onSuccess { overlay.toast("已取消") }.onFailure { overlay.toast(it.userMessage); order.reload() }
                        cancelling = false
                    }
                }
                // 支付渠道确定后在这里拉起支付，结果以服务端订单状态为准
                AppButton("去支付", Modifier.weight(1f)) { overlay.toast("支付功能尚未接入") }
            }
            if (o?.status == OrderStatus.SHIPPED) BottomActionBar(bottomInset) {
                AppButton("确认收货", Modifier.weight(1f), loading = confirming) {
                    scope.launch {
                        if (!overlay.confirm("确认已收到商品？", "请检查商品没有问题后再确认", confirmText = "确认收货")) return@launch
                        confirming = true
                        graph.mall.confirmReceipt(o).onSuccess { overlay.toast("已确认收货") }.onFailure { overlay.toast(it.userMessage); order.reload() }
                        confirming = false
                    }
                }
            }
            if (o?.status == OrderStatus.DONE || o?.status == OrderStatus.CANCELLED) BottomActionBar(bottomInset) {
                // 价格、优惠券和地址都在确认订单页重新取，不沿用旧订单的
                AppButton("再次购买", Modifier.weight(1f), variant = if (o.reviewable) ButtonVariant.Secondary else ButtonVariant.Primary) {
                    Router.push(Pages.ORDER_CONFIRM, mapOf("id" to o.productId, "spec" to o.spec, "count" to o.count))
                }
                if (o.reviewable) AppButton("评价商品", Modifier.weight(1f)) { Router.push(Pages.REVIEW_EDITOR, mapOf("id" to o.id)) }
            }
        }
    }

    @Composable
    private fun OrderInfo(o: Order) {
        val overlay = LocalOverlay.current
        LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
            item {
                AppCard {
                    TitleText(o.status.title)
                    if (o.recipient.address.isNotEmpty()) HintText("${o.recipient.name}  ${o.recipient.phone}\n${o.recipient.address}")
                }
            }
            if (o.shipped) item {
                CellGroup { ListItem("查看物流", icon = AppIcons.PACKAGE, onClick = { Router.push(Pages.SHIPPING, mapOf("id" to o.id)) }) }
            }
            item {
                AppCard(onClick = { Router.push(Pages.PRODUCT_DETAIL, mapOf("id" to o.productId)) }) { OrderItemRow(o.imageUrl, o.title, o.spec, o.count, o.unitCents) }
            }
            item {
                AppCard {
                    Descriptions(
                        listOfNotNull(
                            DescriptionItem("订单编号", o.id, onCopy = { graph.core.system.copyToClipboard(o.id); overlay.toast("已复制") }),
                            DescriptionItem("下单时间", DateTimes.format(DateTimes.fromMillis(o.createdAtMillis))),
                            DescriptionItem("优惠券", "-${Formats.price(o.discountCents)}").takeIf { o.discountCents > 0 },
                            DescriptionItem("合计", o.totalText),
                        ),
                    )
                }
            }
        }
    }
}
