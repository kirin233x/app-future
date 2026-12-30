package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.carsale.CarConfig
import com.carai.app.domain.carsale.ConfigQuote
import com.carai.app.domain.carsale.SaleModel
import com.carai.app.domain.carsale.SaleOption
import com.carai.app.domain.carsale.carPrice
import com.carai.app.domain.carsale.configurable
import com.carai.app.domain.carsale.findModel
import com.carai.app.domain.carsale.orderLink
import com.carai.app.domain.carsale.quote
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.rememberKept
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.ContentSwitch
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.LightStatusBar
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.LazyListScope
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.CircleShape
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

/** 选配：版本、颜色、轮毂、内饰，总价跟着算。参数 model 车型 id；wish 可选，修改心愿单里的那一条 */
@Page(Pages.CAR_CONFIG)
internal class CarConfigPage : AppPage() {
    @Composable
    override fun Content() {
        val wishId = params.optString("wish")
        val wish = remember { graph.carSale.wishes.find(wishId) }
        val models = rememberKept(graph.carSale.models)
        val model = models.value?.findModel(params.optString("model").ifEmpty { wish?.config?.modelId.orEmpty() })
        LightStatusBar()
        OnPicture(dark = true) {
            Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
                if (model != null && model.configurable) Configurator(model, wish?.config, wish?.id)
                else {
                    Box(Modifier.padding(top = topInset.dp)) { BackHeader() }
                    if (models.value != null) EmptyView(i18n("car_sale_not_configurable"), icon = AppIcons.CAR) else StateView(models.loadState, onRetry = models::reload) {}
                }
            }
        }
    }

    @Composable
    private fun ColumnScope.Configurator(model: SaleModel, saved: CarConfig?, wishId: String?) {
        val overlay = LocalOverlay.current
        var config by remember { mutableStateOf(model.quote(saved ?: CarConfig(model.id)).config) }
        val quote = model.quote(config)
        LaunchedEffect(Unit) { if (saved != null && model.quote(saved).changed) overlay.toast(i18n("car_sale_option_changed")) }
        val split = LocalWindowInfo.current.canSplit
        if (split) Row(Modifier.fillMaxSize()) {
            Stage(model, quote, Modifier.weight(1f).fillMaxSize())
            Column(Modifier.weight(1f).padding(top = topInset.dp)) { Options(model, quote, Modifier.weight(1f)) { config = it }; Total(model, quote, wishId) }
        } else {
            Stage(model, quote, Modifier.fillMaxWidth())
            Options(model, quote, Modifier.weight(1f)) { config = it }
            Total(model, quote, wishId)
        }
    }

    @Composable
    private fun Stage(model: SaleModel, quote: ConfigQuote, modifier: Modifier) {
        val bg = AppColors.pageBg
        val split = LocalWindowInfo.current.canSplit
        Column(modifier.background(Brush.verticalGradient(0f to bg, 0.75f to AppColors.divider, 1f to bg)).padding(top = topInset.dp)) {
            BackHeader(i18n("car_sale_config_title", model.id))
            if (split) Box(Modifier.weight(0.6f))
            ContentSwitch(quote.paint?.imageUrl.orEmpty(), Modifier.fillMaxWidth()) { url ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AppImage(url, Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 10.dp, vertical = 14.dp).aspectRatio(ART_RATIO), ContentScale.Fit, placeholder = Color.Transparent, contentDescription = quote.summary)
                }
            }
            if (split) Box(Modifier.weight(1f))
        }
    }

    @Composable
    private fun Options(model: SaleModel, quote: ConfigQuote, modifier: Modifier, onChange: (CarConfig) -> Unit) {
        val c = quote.config
        // 左右分开时只占半屏，不能按整个窗口的宽度留边
        val sides = if (LocalWindowInfo.current.canSplit) PaddingValues(start = 18.dp, end = 18.dp, bottom = 24.dp) else readablePadding(bottom = 24.dp)
        LazyColumn(modifier.fillMaxWidth(), contentPadding = sides, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            group(i18n("car_sale_trim"), model.trims, c.trimId, base = true) { onChange(c.copy(trimId = it)) }
            item(key = "paint") {
                val paint = quote.paint
                SaleSection(i18n("car_sale_paint"), paint?.let { "${it.name}  ${extra(it.priceCents)}" }.orEmpty())
                LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                    items(model.paints, key = { it.id }) { p ->
                        val selected = p.id == c.paintId
                        Box(Modifier.a11y("${p.name} ${extra(p.priceCents)}", selected = selected).plainClick { onChange(c.copy(paintId = p.id)) }.size(48.dp), contentAlignment = Alignment.Center) {
                            if (selected) Box(Modifier.size(40.dp).border(2.dp, AppColors.textPrimary, CircleShape))
                            Box(Modifier.size(30.dp).background(parseColor(p.swatch) ?: AppColors.subtleBg, CircleShape).border(1.dp, AppColors.textPrimary.copy(alpha = 0.3f), CircleShape))
                        }
                    }
                }
            }
            group(i18n("car_sale_wheel"), model.wheels, c.wheelId) { onChange(c.copy(wheelId = it)) }
            group(i18n("car_sale_interior"), model.interiors, c.interiorId) { onChange(c.copy(interiorId = it)) }
        }
    }

    @Composable
    private fun Total(model: SaleModel, quote: ConfigQuote, wishId: String?) {
        val overlay = LocalOverlay.current
        val open = rememberLinkOpener(WebScenes.CAR_SALE.id)
        val wishes = graph.carSale.wishes
        val items by wishes.items.collectAsState()
        val saved = items.any { it.config == quote.config }
        Column(Modifier.fillMaxWidth().background(AppColors.cardBg).padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = (bottomInset + 14f).dp), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                HintText(quote.summary, Modifier.weight(1f), maxLines = 2)
                Text(carPrice(quote.totalCents), color = AppColors.textPrimary, fontSize = AppFonts.title * 1.25f, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                val label = if (saved) i18n("car_sale_in_wish") else if (wishId != null) i18n("car_sale_save_wish") else i18n("car_sale_add_wish")
                PillButton(label, Modifier.weight(1f), primary = false) {
                    if (saved) Router.push(Pages.CAR_WISHES)
                    else {
                        wishes.save(quote, wishId)
                        graph.core.tracker.click("car_wish_save", mapOf("model" to model.id))
                        overlay.toastSuccess(if (wishId != null) i18n("car_sale_wish_updated") else i18n("car_sale_wish_saved"))
                    }
                }
                PillButton(i18n("car_sale_buy"), Modifier.weight(1f)) {
                    if (Router.ensure(LoginRequired)) {
                        graph.core.tracker.click("car_order_start", mapOf("model" to model.id))
                        graph.carSale.orders.expire()
                        open(model.orderLink(quote.config))
                    }
                }
            }
        }
    }
}

/** 标配不写价格，加价写「+¥8,000」 */
private fun extra(cents: Long): String = if (cents <= 0) i18n("car_sale_standard") else "+" + carPrice(cents)

/** 一组单选；[base] 表示价格是整车价，不是加价 */
private fun LazyListScope.group(title: String, options: List<SaleOption>, selected: String, base: Boolean = false, onPick: (String) -> Unit) {
    if (options.isEmpty()) return
    item(key = title) { SaleSection(title) }
    items(options, key = { "$title:${it.id}" }) { o ->
        val on = o.id == selected
        val shape = RoundedCornerShape(16.dp)
        val price = if (base) carPrice(o.priceCents) else extra(o.priceCents)
        Row(
            Modifier.a11y("${o.name} ${o.hint} $price", selected = on).plainClick { onPick(o.id) }.fillMaxWidth().heightIn(min = 64.dp).clip(shape).background(AppColors.cardBg)
                .border(if (on) 1.5.dp else 1.dp, if (on) AppColors.textPrimary else AppColors.divider, shape).padding(horizontal = AppDimens.space4, vertical = AppDimens.space3),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(o.name, color = AppColors.textPrimary, fontSize = AppFonts.body, fontWeight = FontWeight.SemiBold)
                if (o.hint.isNotEmpty()) HintText(o.hint)
            }
            Text(price, color = AppColors.textPrimary, fontSize = AppFonts.body, maxLines = 1)
        }
    }
}
