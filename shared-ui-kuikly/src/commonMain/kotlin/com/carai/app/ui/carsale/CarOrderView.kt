package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.carsale.CarAddon
import com.carai.app.domain.carsale.CarOrder
import com.carai.app.domain.carsale.CarOrderStage
import com.carai.app.domain.carsale.CarOrderTodo
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.common.HeaderHeight
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.RefreshList
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.Reveal
import com.carai.app.uikit.motion.RevealFrom
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxScope
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * 整车订单：首屏是你的车和交付日期，往下是进度、待办、精品和订单信息。固定用深色。爱车页和订单链接打开的页面共用。
 * [header] 自己不留状态栏高度，由 [top] 留出，高度是 [HeaderHeight]；[daysLeft] 离交付还有几天；[onLeave] 在打开付款、合同网页时调用
 */
@Composable
internal fun CarOrderView(order: CarOrder, daysLeft: Int?, top: Float, bottom: Float, refreshing: Boolean, onRefresh: () -> Unit, onLeave: () -> Unit, header: @Composable () -> Unit) {
    val openLink = rememberLinkOpener(WebScenes.CAR_SALE.id)
    val open: (String) -> Unit = { onLeave(); openLink(it) }
    val list = rememberLazyListState()
    TabBarScrollEffect(list)
    OnPicture(dark = true) {
        val sides = readablePadding()
        Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            RefreshList(refreshing, onRefresh, state = list, contentPadding = PaddingValues(bottom = (bottom + 16f).dp), topInset = top.dp + HeaderHeight) {
                item(key = "hero") { Box { Overscroll(order); Hero(order, daysLeft, top.dp + HeaderHeight, bottom, open) } }
                order.step?.let { step -> item(key = "progress") { Column(Modifier.padding(sides)) { SaleSection(i18n("car_sale_progress")); Timeline(order, step) } } }
                if (order.todos.isNotEmpty()) item(key = "todos") {
                    Column(Modifier.padding(sides)) {
                        SaleSection(i18n("car_sale_todos"))
                        AppCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
                            order.todos.forEachIndexed { i, t -> if (i > 0) AppDivider(); TodoRow(t) { open(t.link) } }
                        }
                    }
                }
                if (order.addons.isNotEmpty()) item(key = "addons") { Column(Modifier.padding(sides)) { SaleSection(i18n("car_sale_accessories")); Addons(order.addons, order.addonHint) } }
                item(key = "more") {
                    Column(Modifier.padding(sides)) {
                        SaleSection(i18n("car_sale_order_info"))
                        CellGroup {
                            if (order.config.isNotEmpty()) ListItem(i18n("car_sale_config"), showArrow = false, subtitle = order.config)
                            if (order.contractUrl.isNotEmpty()) ListItem(i18n("car_sale_contract"), order.id, onClick = { open(order.contractUrl) })
                            if (order.deliveryCenter.isNotEmpty()) ListItem(i18n("car_sale_center"), order.deliveryCenter, showArrow = false)
                        }
                    }
                }
            }
            FadingHeader(list, top, header)
        }
    }
}

/** 首屏的底色：从车漆的颜色过渡到深色 */
@Composable
internal fun orderBackdrop(order: CarOrder): Brush {
    val bg = AppColors.pageBg
    val tint = parseColor(order.tint) ?: AppColors.divider
    return Brush.verticalGradient(0f to tint.copy(alpha = 0.16f), 0.36f to tint.copy(alpha = 0.72f), 0.74f to bg, 1f to bg)
}

/** 往下拉时首屏上方露出来的部分，和首屏最上面同一个颜色 */
@Composable
private fun BoxScope.Overscroll(order: CarOrder) {
    val tint = parseColor(order.tint) ?: AppColors.divider
    Box(Modifier.align(Alignment.TopCenter).offset(y = (-OVERSCROLL).dp).fillMaxWidth().height(OVERSCROLL.dp).background(tint.copy(alpha = 0.16f)))
}

private const val OVERSCROLL = 400

@Composable
private fun Hero(order: CarOrder, daysLeft: Int?, top: Dp, bottom: Float, open: (String) -> Unit) {
    val window = LocalWindowInfo.current
    Column(
        Modifier.fillMaxWidth().height(maxOf(window.heightDp, 640f).dp).background(orderBackdrop(order)).padding(top = top + AppDimens.space4, bottom = bottom.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (order.deliveryText.isNotEmpty()) Text(i18n("car_sale_delivery"), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textBody, letterSpacing = 3.sp))
        Text(order.deliveryText.ifEmpty { order.stage.title }, style = TextStyle(fontSize = AppFonts.display * 1.55f, color = AppColors.textPrimary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
        Text(listOf(order.modelName, order.configBrief).filter { it.isNotEmpty() }.joinToString(" · "), Modifier.padding(horizontal = AppDimens.space5), color = AppColors.textBody, fontSize = AppFonts.caption, textAlign = TextAlign.Center)
        val art = i18n("car_sale_art", order.modelName, (order.painted * 100).roundToInt())
        // 比正中间高一点，离日期更近
        Box(Modifier.weight(0.35f))
        Reveal(from = RevealFrom.END) { CarSketch(order.sketchUrl, order.imageUrl, order.painted, Modifier.widthIn(max = 560.dp).fillMaxWidth().a11y(art)) }
        Box(Modifier.weight(0.65f))
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val facts = listOfNotNull(
                order.stage.title to i18n("car_sale_now"),
                order.step?.let { "${it + 1} / ${CarOrderStage.steps.size}" to i18n("car_sale_progress") },
                daysLeft?.let { i18n("car_sale_days", it) to i18n("car_sale_days_left") },
            )
            FactRow(facts)
            val main = order.todos.firstOrNull { it.urgent } ?: order.todos.firstOrNull()
            Row(Modifier.fillMaxWidth().padding(top = AppDimens.space5), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                if (order.advisorPhone.isNotEmpty()) PillButton(i18n("car_sale_advisor"), Modifier.weight(1f), primary = main == null) { Kit.core.system.dial(order.advisorPhone) }
                if (main != null) PillButton(main.title, Modifier.weight(1f)) { open(main.link) }
            }
            if (main != null && main.hint.isNotEmpty()) HintText(main.hint, Modifier.padding(top = 10.dp))
            Box(Modifier.padding(vertical = 10.dp)) { AppIcon(AppIcons.ARROW_DOWN, size = AppDimens.iconM, tint = AppColors.textBody) }
        }
    }
}

/** 竖着的进度：走过的白色，正在进行的用强调色，没到的是空心圆 */
@Composable
private fun Timeline(order: CarOrder, step: Int) {
    AppCard(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 2.dp)) {
        CarOrderStage.steps.forEachIndexed { i, stage ->
            val now = i == step
            val color = if (now) AppColors.warning else AppColors.textPrimary
            Box(Modifier.fillMaxWidth()) {
                // 竖线跟着这一行的高度走，字号放大时也接得上
                if (i < CarOrderStage.steps.lastIndex) Box(Modifier.matchParentSize().padding(start = 4.dp, top = 20.dp)) {
                    Box(Modifier.fillMaxHeight().width(2.dp).background(if (i < step) AppColors.textSecondary else AppColors.track))
                }
                Row(Modifier.fillMaxWidth()) {
                    val dot = Modifier.padding(top = 6.dp).size(10.dp)
                    Box(if (i <= step) dot.background(color, CircleShape) else dot.border(1.5.dp, AppColors.disabled, CircleShape))
                    Text(
                        stage.title, Modifier.weight(1f).padding(start = AppDimens.space4, bottom = AppDimens.space4),
                        color = if (i <= step) AppColors.textPrimary else AppColors.textSecondary, fontSize = AppFonts.body, fontWeight = if (i <= step) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    Text(order.textOf(stage), Modifier.padding(start = AppDimens.space2), color = if (now) color else AppColors.textSecondary, fontSize = AppFonts.caption)
                }
            }
        }
    }
}

/** 要用户做的一件事：订单里和爱车页的提醒是同一个样子 */
@Composable
internal fun TodoRow(todo: CarOrderTodo, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(todo.title, color = AppColors.textPrimary, fontSize = AppFonts.body, fontWeight = FontWeight.SemiBold)
            if (todo.hint.isNotEmpty()) HintText(todo.hint, maxLines = 2)
        }
        if (todo.action.isNotEmpty()) PillButton(todo.action, primary = todo.urgent, height = 36.dp, onClick = onClick)
    }
}

/** 爱车页上的提醒：订单有事要马上办 */
@Composable
internal fun CarOrderNotice(order: CarOrder, todo: CarOrderTodo, onLeave: () -> Unit) {
    val open = rememberLinkOpener(WebScenes.CAR_SALE.id)
    AppCard(contentPadding = PaddingValues(horizontal = AppDimens.space4, vertical = AppDimens.space1)) {
        TodoRow(todo.copy(title = "${order.modelName} · ${todo.title}")) { onLeave(); open(todo.link) }
    }
}

@Composable
private fun Addons(addons: List<CarAddon>, hint: String) {
    if (hint.isNotEmpty()) HintText(hint, Modifier.padding(bottom = AppDimens.space3))
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        items(addons, key = { it.productId }) { a ->
            Column(Modifier.a11y("${a.title} ${a.price}").pressable { Router.push(Pages.PRODUCT_DETAIL, mapOf("id" to a.productId)) }.width(142.dp).clip(RoundedCornerShape(16.dp)).background(AppColors.cardBg)) {
                AppImage(a.imageUrl, Modifier.fillMaxWidth().aspectRatio(1.36f), placeholder = Color.Transparent)
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(a.title, color = AppColors.textPrimary, fontSize = AppFonts.body, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    HintText(a.price, maxLines = 1)
                }
            }
        }
    }
}
