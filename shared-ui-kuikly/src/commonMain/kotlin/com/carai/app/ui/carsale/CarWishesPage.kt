package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.carsale.SaleModel
import com.carai.app.domain.carsale.WishItem
import com.carai.app.domain.carsale.carPrice
import com.carai.app.domain.carsale.configurable
import com.carai.app.domain.carsale.findModel
import com.carai.app.domain.carsale.orderLink
import com.carai.app.domain.carsale.quote
import com.carai.app.domain.carsale.savedAmount
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetTextButton
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.rememberKept
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.LightStatusBar
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 心愿单：选好了、还没下单的配置 */
@Page(Pages.CAR_WISHES)
internal class CarWishesPage : AppPage() {
    @Composable
    override fun Content() {
        val wishes by graph.carSale.wishes.items.collectAsState()
        val models = rememberKept(graph.carSale.models)
        var editing by remember { mutableStateOf(false) }
        LightStatusBar()
        OnPicture(dark = true) {
            Column(Modifier.fillMaxSize().background(AppColors.pageBg).padding(top = topInset.dp)) {
                BackHeader(i18n("car_sale_wish")) { if (wishes.isNotEmpty()) SheetTextButton(if (editing) i18n("ui_done") else i18n("car_sale_edit")) { editing = !editing } }
                if (wishes.isEmpty()) EmptyView(i18n("car_sale_wish_empty"), icon = AppIcons.HEART) { PillButton(i18n("car_home_shop"), height = 44.dp) { Router.push(Pages.CAR_MODEL) } }
                else StateView(models.loadState, onRetry = models::reload) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 8.dp, bottom = (bottomInset + 24).dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(wishes, key = { it.id }) { w -> Wish(w, models.value?.findModel(w.config.modelId), editing) }
                        item(key = "add") { PillButton(i18n("car_sale_add_model"), Modifier.fillMaxWidth(), primary = false) { Router.push(Pages.CAR_MODEL) } }
                    }
                }
            }
        }
    }

    @Composable
    private fun Wish(wish: WishItem, model: SaleModel?, editing: Boolean) {
        val overlay = LocalOverlay.current
        val open = rememberLinkOpener(WebScenes.CAR_SALE.id)
        val usable = model?.takeIf { it.configurable }
        val quote = usable?.quote(wish.config)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) {
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(AppColors.divider, AppColors.cardBg)))) {
                Text(model?.name ?: wish.config.modelId, Modifier.padding(start = 18.dp, top = 14.dp), color = AppColors.textPrimary, fontSize = AppFonts.title * 1.2f, fontWeight = FontWeight.Bold)
                if (quote != null) AppImage(quote.paint?.imageUrl, Modifier.align(Alignment.BottomEnd).padding(top = 26.dp, end = 8.dp).height(104.dp).aspectRatio(ART_RATIO), ContentScale.Fit, placeholder = Color.Transparent)
                if (editing) Box(Modifier.align(Alignment.TopEnd)) {
                    AppIconButton(AppIcons.DELETE, i18n("common_delete"), tint = AppColors.textPrimary) { graph.carSale.wishes.remove(wish.id); overlay.toast(i18n("car_sale_wish_removed")) }
                }
            }
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                if (usable == null || quote == null) { HintText(i18n("car_sale_wish_unavailable")); return@Column }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3), verticalAlignment = Alignment.CenterVertically) {
                    HintText(quote.summary, Modifier.weight(1f), maxLines = 2)
                    Text(carPrice(quote.totalCents), color = AppColors.textPrimary, fontSize = AppFonts.title, fontWeight = FontWeight.SemiBold)
                }
                HintText(i18n("car_sale_wish_time", DateTimes.formatMillis(wish.savedAtMillis, "yyyy-MM-dd")))
                wish.savedAmount(quote)?.let { Text(i18n("car_sale_wish_cheaper", carPrice(it)), color = AppColors.warning, fontSize = AppFonts.caption) }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(i18n("car_sale_wish_edit"), Modifier.weight(1f), primary = false, height = 44.dp) { Router.push(Pages.CAR_CONFIG, mapOf("model" to usable.id, "wish" to wish.id)) }
                    PillButton(i18n("car_sale_buy"), Modifier.weight(1f), height = 44.dp) {
                        if (Router.ensure(LoginRequired)) { graph.carSale.orders.expire(); open(usable.orderLink(quote.config)) }
                    }
                }
            }
        }
    }
}
