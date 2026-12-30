package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.carsale.CarAddon
import com.carai.app.domain.carsale.CarOrder
import com.carai.app.domain.carsale.CarOrderStage
import com.carai.app.domain.carsale.CarOrderTodo
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.RefreshList
import com.carai.app.uikit.components.StepItem
import com.carai.app.uikit.components.Steps
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.Reveal
import com.carai.app.uikit.motion.RevealFrom
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 在等的车：什么时候提车、造到哪了、现在要做什么。爱车页和订单链接打开的页面共用。
 * [header] 自己不留状态栏高度，由 [top] 留出；[onLeave] 在打开付款、合同网页时调用
 */
@Composable
internal fun CarOrderView(order: CarOrder, top: Float, bottom: Float, refreshing: Boolean, onRefresh: () -> Unit, onLeave: () -> Unit, header: @Composable () -> Unit) {
    val openLink = rememberLinkOpener(WebScenes.CAR_SALE.id)
    val open: (String) -> Unit = { onLeave(); openLink(it) }
    val list = rememberLazyListState()
    TabBarScrollEffect(list)
    val sides = readablePadding()
    // 底色和车漆相配；深色外观下只带一点颜色，文字才看得清
    val tint = (parseColor(order.tint) ?: AppColors.brandSoft).copy(alpha = if (AppColors.isDark) 0.22f else 1f)
    RefreshList(refreshing, onRefresh, Modifier.background(AppColors.pageBg), list, PaddingValues(bottom = bottom.dp), topInset = top.dp) {
        item(key = "hero") {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to tint, 0.35f to tint, 1f to tint.copy(alpha = 0f))).padding(top = top.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                header()
                Box(Modifier.padding(sides)) { DeliverySummary(order) }
                val done = i18n("car_sale_art", order.modelName, (order.painted * 100).roundToInt())
                Reveal(from = RevealFrom.END) { CarSketch(order.sketchUrl, order.imageUrl, order.painted, Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(vertical = AppDimens.space2).a11y(done)) }
                if (order.painted in 0.01f..0.99f) HintText(i18n("car_sale_painted_hint"))
            }
        }
        item(key = "progress") {
            AppCard(modifier = Modifier.padding(sides).padding(top = AppDimens.gap)) {
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                    order.step?.let { Steps(CarOrderStage.steps.map { s -> StepItem(s.title) }, it) }
                    if (order.todos.isNotEmpty()) TitleText(i18n("car_sale_todo"))
                    order.todos.forEach { TodoRow(it) { open(it.link) } }
                }
            }
        }
        if (order.addons.isNotEmpty()) item(key = "addons") { Box(Modifier.padding(sides).padding(top = AppDimens.gap)) { Addons(order.addons, order.addonHint) } }
        item(key = "more") {
            Box(Modifier.padding(sides).padding(top = AppDimens.gap)) {
                CellGroup {
                    if (order.config.isNotEmpty()) ListItem(i18n("car_sale_config"), showArrow = false, subtitle = order.config)
                    if (order.contractUrl.isNotEmpty()) ListItem(i18n("car_sale_contract"), order.id, onClick = { open(order.contractUrl) })
                    if (order.advisorPhone.isNotEmpty()) ListItem(i18n("car_sale_advisor"), icon = AppIcons.PHONE, onClick = { Kit.core.system.dial(order.advisorPhone) })
                }
            }
        }
    }
}

@Composable
private fun DeliverySummary(order: CarOrder) {
    Row(Modifier.fillMaxWidth().padding(horizontal = AppDimens.space1, vertical = AppDimens.space2), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        Column(Modifier.weight(1f)) {
            Text(order.deliveryText.ifEmpty { order.stage.title }, color = AppColors.textPrimary, fontSize = AppFonts.display * 1.25f, fontWeight = FontWeight.SemiBold)
            if (order.deliveryHint.isNotEmpty()) HintText(order.deliveryHint)
        }
        order.step?.let { Tag(i18n("car_sale_step", it + 1, CarOrderStage.steps.size), Modifier.padding(top = AppDimens.space2), color = AppColors.textPrimary) }
    }
}

/** 要用户做的一件事：订单里和爱车页的提醒是同一个样子 */
@Composable
internal fun TodoRow(todo: CarOrderTodo, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        Column(Modifier.weight(1f)) {
            Text(todo.title, color = AppColors.textPrimary, fontSize = AppFonts.body, fontWeight = FontWeight.SemiBold)
            if (todo.hint.isNotEmpty()) HintText(todo.hint, maxLines = 2)
        }
        if (todo.action.isNotEmpty()) AppButton(todo.action, size = ButtonSize.Medium, pill = true, onClick = onClick)
    }
}

/** 爱车页上的提醒：新车有事要马上办 */
@Composable
internal fun CarOrderNotice(order: CarOrder, todo: CarOrderTodo, onLeave: () -> Unit) {
    val open = rememberLinkOpener(WebScenes.CAR_SALE.id)
    val tint = (parseColor(order.tint) ?: AppColors.brandSoft).copy(alpha = if (AppColors.isDark) 0.22f else 1f)
    Box(Modifier.fillMaxWidth().background(tint, RoundedCornerShape(AppDimens.radiusCard)).padding(horizontal = AppDimens.space4, vertical = AppDimens.space3)) {
        TodoRow(todo.copy(title = "${order.modelName} · ${todo.title}")) { onLeave(); open(todo.link) }
    }
}

@Composable
private fun Addons(addons: List<CarAddon>, hint: String) {
    AppCard(i18n("car_sale_addons"), subtitle = hint.ifEmpty { null }) {
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            items(addons, key = { it.productId }) { a ->
                Column(Modifier.width(132.dp).a11y("${a.title} ${a.price}").pressable { Router.push(Pages.PRODUCT_DETAIL, mapOf("id" to a.productId)) }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AppImage(a.imageUrl, Modifier.fillMaxWidth().aspectRatio(1.25f), shape = RoundedCornerShape(AppDimens.radiusBlock))
                    BodyText(a.title, Modifier.padding(top = AppDimens.space1), maxLines = 1)
                    HintText(a.price, maxLines = 1)
                }
            }
        }
    }
}
