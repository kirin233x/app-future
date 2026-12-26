package com.carai.app.ui.order

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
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
            AppTopBar(i18n("order_shipping"), topInset)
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
                            DescriptionItem(i18n("order_carrier"), s.company),
                            DescriptionItem(i18n("order_tracking_number"), s.trackingNo, onCopy = { graph.core.system.copyToClipboard(s.trackingNo); overlay.toast(i18n("order_copied")) }),
                        ),
                    )
                }
            }
            item(key = "events") {
                AppCard(i18n("order_tracking")) {
                    if (s.events.isEmpty()) HintText(i18n("order_no_tracking_yet"))
                    else Timeline(s.events.mapIndexed { i, e -> TimelineItem(e.text, DateTimes.formatMillis(e.timeMillis, "MM-dd HH:mm"), state = if (i == 0) TimelineState.CURRENT else TimelineState.DONE) })
                }
            }
        }
    }
}
