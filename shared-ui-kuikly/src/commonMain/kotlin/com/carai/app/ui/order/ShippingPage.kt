package com.carai.app.ui.order

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.tr
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.order.Shipping
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.DescriptionItem
import com.carai.app.uikit.components.Descriptions
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Timeline
import com.carai.app.uikit.components.TimelineItem
import com.carai.app.uikit.components.TimelineState
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 物流信息。参数：id=订单 id */
@Page(Pages.SHIPPING)
internal class ShippingPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val shipping = rememberResource(id) { graph.mall.orderRepository.shipping(id) }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("物流信息", "Shipping"), topInset)
            StateView(shipping.loadState, onRetry = shipping::reload) { shipping.value?.let { ShippingInfo(it) } }
        }
    }

    @Composable
    private fun ShippingInfo(s: Shipping) {
        val overlay = LocalOverlay.current
        LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
            item(key = "company") {
                AppCard {
                    Descriptions(
                        listOf(
                            DescriptionItem(tr("物流公司", "Carrier"), s.company),
                            DescriptionItem(tr("运单号", "Tracking number"), s.trackingNo, onCopy = { graph.core.system.copyToClipboard(s.trackingNo); overlay.toast(tr("已复制", "Copied")) }),
                        ),
                    )
                }
            }
            item(key = "events") {
                AppCard(tr("物流动态", "Tracking")) {
                    if (s.events.isEmpty()) HintText(tr("刚发货，还没有物流动态", "Just shipped. No tracking updates yet."))
                    else Timeline(s.events.mapIndexed { i, e -> TimelineItem(e.text, DateTimes.formatMillis(e.timeMillis, "MM-dd HH:mm"), state = if (i == 0) TimelineState.CURRENT else TimelineState.DONE) })
                }
            }
        }
    }
}
