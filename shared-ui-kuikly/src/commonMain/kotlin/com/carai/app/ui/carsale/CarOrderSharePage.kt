package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.share.ShareContent
import com.carai.app.domain.carsale.CarOrder
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.AppRoutes
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.graphics.QrCode
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.components.share.localShareImage
import com.carai.app.uikit.components.share.share
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.LightStatusBar
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.rememberSnapshotState
import com.carai.app.uikit.util.snapshotTarget
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/**
 * 分享订单海报。参数 id。
 * 海报会发到别处：不放订单号、价格、付款状态和交付中心；二维码打开的是这款车，不是订单
 */
@Page(Pages.CAR_ORDER_SHARE)
internal class CarOrderSharePage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val order = rememberResource(id) {
            val found = graph.carSale.orders.find(id)?.let { AppResult.Success(it) } ?: graph.carSale.orders.load(id)
            // 网络图片要先下载到本地，海报才能存成图片
            found.map { it.copy(sketchUrl = graph.core.localShareImage(it.sketchUrl), imageUrl = graph.core.localShareImage(it.imageUrl)) }
        }
        LightStatusBar()
        OnPicture(dark = true) {
            Column(Modifier.fillMaxSize().background(AppColors.pageBg).padding(top = topInset.dp)) {
                BackHeader(i18n("car_sale_share_order"))
                StateView(order.loadState, onRetry = order::reload) { order.value?.let { ShareContentView(it) } }
            }
        }
    }

    @Composable
    private fun ShareContentView(order: CarOrder) {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val snapshot = rememberSnapshotState()
        var showTime by remember { mutableStateOf(true) }
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                item(key = "poster") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    // 细边只为了和页面分开，不存进图片
                    Box(Modifier.border(1.dp, AppColors.divider).padding(1.dp)) { OrderPoster(order, showTime, Modifier.width(300.dp).snapshotTarget(snapshot)) }
                } }
                if (order.deliveryText.isNotEmpty()) item(key = "time") {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.cardBg).padding(horizontal = AppDimens.space4).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(i18n("car_sale_share_show_time"), Modifier.weight(1f), color = AppColors.textPrimary, fontSize = AppFonts.body)
                        AppSwitch(showTime, { showTime = it }, label = i18n("car_sale_share_show_time"))
                    }
                }
            }
            PillButton(i18n("car_sale_share_action"), Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = (bottomInset + 14f).dp)) {
                scope.launch {
                    overlay.withLoading { snapshot.capture(graph.core) }
                        .onSuccess { overlay.share(ShareContent.Image(it, i18n("car_sale_share_text", order.modelName, i18n("car_sale_share_line")))) }
                        .onFailure(overlay::showError)
                }
            }
        }
    }
}

@Composable
private fun OrderPoster(order: CarOrder, showTime: Boolean, modifier: Modifier) {
    // 存成图片时圆角外面是透明的，发到别处会变黑，所以海报本身不做圆角
    Column(modifier.background(AppColors.pageBg).background(orderBackdrop(order))) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp)) {
            Text(order.modelName, style = TextStyle(fontSize = AppFonts.display * 1.45f, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
            Text(i18n("car_sale_share_line"), Modifier.padding(top = 6.dp), style = TextStyle(fontSize = AppFonts.title, color = AppColors.textPrimary, fontWeight = FontWeight.Light, letterSpacing = 3.sp))
        }
        CarSketch(order.sketchUrl, order.imageUrl, order.painted, Modifier.fillMaxWidth().padding(top = 44.dp, bottom = 56.dp))
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                Text(order.configBrief, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textPrimary, fontWeight = FontWeight.Medium))
                if (showTime && order.deliveryText.isNotEmpty()) HintText(i18n("car_sale_share_time", order.deliveryText))
                HintText(i18n("car_sale_share_scan"))
            }
            Box(Modifier.clip(RoundedCornerShape(10.dp))) { QrCode(AppRoutes.shareUrl("/models/${order.modelId}"), size = 84.dp, quietZone = 2) }
        }
    }
}
