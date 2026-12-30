package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.AppGraph
import com.carai.app.domain.carsale.SaleModel
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppBottomSheet
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.page.Kit
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp

/** 一款车的详情：参数、挑颜色、已有车的人怎么换。海报上滑或点「了解更多」打开 */
@Composable
internal fun ModelSheet(graph: AppGraph, model: SaleModel, visible: Boolean, onDismiss: () -> Unit) {
    val garage by graph.carApi.garage.collectAsState(graph.carApi.garageNow)
    val dark by Kit.core.theme.isDark.collectAsState()
    // 海报上用的是深色外观，面板回到 App 自己的
    OnPicture(dark) {
        AppBottomSheet(visible, onDismiss, title = model.name, maxHeightFraction = 0.72f, containerColor = AppColors.pageBg) {
            LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = AppDimens.pagePadding, vertical = AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                if (model.price.isNotEmpty() || model.specs.isNotEmpty()) item { Specs(model) }
                if (model.paints.isNotEmpty()) item { key(model.id) { PaintPicker(model) } }
                garage.current?.let { car ->
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                            Choice(i18n("car_sale_trade_in"), i18n("car_sale_trade_in_hint", car.name), Modifier.weight(1f)) { Router.push(Pages.BOOKING, mapOf("type" to "test_drive", "model" to model.id)) }
                            Choice(i18n("car_sale_add_car"), i18n("car_sale_add_car_hint"), Modifier.weight(1f), onClick = null)
                        }
                    }
                }
            }
            SaleActions(model, Modifier.padding(horizontal = AppDimens.space5, vertical = AppDimens.space3))
        }
    }
}

@Composable
private fun Specs(model: SaleModel) = Column(Modifier.fillMaxWidth().padding(horizontal = AppDimens.space1), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
    if (model.price.isNotEmpty()) TitleText(i18n("car_sale_price_from", model.price))
    if (model.specs.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
        model.specs.take(3).forEach { s ->
            Column(Modifier.weight(1f)) {
                Text(s.value, color = AppColors.textPrimary, fontSize = AppFonts.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                HintText(s.label, maxLines = 1)
            }
        }
    }
}

/** 点一个颜色，漆从车头刷到车尾 */
@Composable
private fun PaintPicker(model: SaleModel) {
    var picked by remember { mutableStateOf<String?>(null) }
    val paint = model.paints.firstOrNull { it.id == picked }
    AppCard {
        // 换颜色时重新刷一遍，不从半截开始
        key(picked) {
            var started by remember { mutableStateOf(AppMotion.reduced) }
            LaunchedEffect(Unit) { started = true }
            val painted by animateFloatAsState(if (paint != null && started) 1f else 0f, tween(PAINT_MS, easing = AppMotion.standard))
            CarSketch(model.sketchUrl, paint?.imageUrl.orEmpty(), painted, Modifier.fillMaxWidth().padding(horizontal = AppDimens.space3))
        }
        HintText(paint?.name ?: i18n("car_sale_pick_color"), Modifier.align(Alignment.CenterHorizontally))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            model.paints.forEach { p ->
                val selected = p.id == picked
                Box(Modifier.a11y(p.name, selected = selected).plainClick { picked = p.id }.size(AppDimens.touchTarget), contentAlignment = Alignment.Center) {
                    if (selected) Box(Modifier.size(36.dp).border(2.dp, AppColors.textPrimary, CircleShape))
                    Box(Modifier.size(26.dp).background(parseColor(p.swatch) ?: AppColors.subtleBg, CircleShape).border(1.dp, AppColors.track, CircleShape))
                }
            }
        }
    }
}

private const val PAINT_MS = 700

@Composable
private fun Choice(title: String, hint: String, modifier: Modifier, onClick: (() -> Unit)?) = Box(modifier) {
    AppCard(onClick = onClick) {
        TitleText(title)
        HintText(hint, maxLines = 2)
    }
}
