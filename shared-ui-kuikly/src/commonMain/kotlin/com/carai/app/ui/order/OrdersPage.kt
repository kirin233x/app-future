package com.carai.app.ui.order

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.tr
import com.carai.app.core.paging.Paginator
import com.carai.app.core.util.Formats
import com.carai.app.domain.order.Order
import com.carai.app.domain.order.OrderChanged
import com.carai.app.domain.order.OrderStatus
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.PriceText
import com.carai.app.uikit.components.TabPager
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 我的订单：按状态分页签。参数 filter 指定初始页签，取值是 [OrderStatus.id] */
@Page(Pages.ORDERS)
internal class OrdersPage : AppPage() {
    @Composable
    override fun Content() {
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("我的订单", "My orders"), topInset)
            val initial = remember { TABS.indexOfFirst { it.id == params.optString("filter") } + 1 }
            TabPager(listOf(tr("全部", "All")) + TABS.map { it.title }, Modifier.weight(1f), state = rememberPagerState(initial) { TABS.size + 1 }) { OrderList(TABS.getOrNull(it - 1)) }
        }
    }

    @Composable
    private fun OrderList(status: OrderStatus?) {
        val scope = rememberSafeScope()
        val list = remember { Paginator<Order>(scope, keyOf = { it.id }) { cursor, size -> graph.mall.orderRepository.list(status, cursor, size) } }
        LaunchedEffect(Unit) { list.refresh() }
        // 状态变化会让订单换页签，直接重新拉取
        LaunchedEffect(Unit) { graph.core.events.events<OrderChanged>().collect { list.refresh() } }
        PagingList(
            list, Modifier.fillMaxSize(), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp, emptyText = tr("暂无订单", "No orders"),
            emptyAction = if (status == null) ({ AppButton(tr("去商城看看", "Browse the shop"), Modifier.width(180.dp)) { Router.toMain("mall") } }) else null,
        ) { o ->
            AppCard(onClick = { Router.push(Pages.ORDER_DETAIL, mapOf("id" to o.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HintText(tr("订单 ${o.id}", "Order ${o.id}"), Modifier.weight(1f), maxLines = 1)
                    BodyText(o.status.title)
                }
                OrderItemRow(o.imageUrl, o.title, o.spec, o.count, o.unitCents)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space2, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    HintText(if (o.discountCents > 0) tr("已减 ${Formats.price(o.discountCents)}  合计", "${Formats.price(o.discountCents)} off  Total") else tr("合计", "Total"), maxLines = 1)
                    BodyText(o.totalText, maxLines = 1)
                }
            }
        }
    }

    private companion object {
        val TABS = listOf(OrderStatus.UNPAID, OrderStatus.PAID, OrderStatus.SHIPPED, OrderStatus.DONE)
    }
}

/** 减免后的金额，带积分时一起显示 */
internal val Order.totalText: String get() = Formats.price(totalCents) + if (totalPoints > 0) tr(" + $totalPoints 积分", " + $totalPoints points") else ""

/** 订单里的商品行：图、标题、规格 × 数量、单价 */
@Composable
internal fun OrderItemRow(imageUrl: String, title: String, spec: String, count: Int, unitCents: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        AppImage(imageUrl, Modifier.size(72.dp).clip(RoundedCornerShape(AppDimens.radiusBlock)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
            BodyText(title, maxLines = 2)
            HintText(listOf(spec, "× $count").filter { it.isNotEmpty() }.joinToString("  "), maxLines = 1)
            PriceText(unitCents)
        }
    }
}
