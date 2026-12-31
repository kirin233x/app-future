package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.carsale.CarSlot
import com.carai.app.domain.carsale.carPrice
import com.carai.app.domain.carsale.carSlots
import com.carai.app.domain.carsale.findModel
import com.carai.app.domain.carsale.preferred
import com.carai.app.domain.carsale.quote
import com.carai.app.domain.config.Flags
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.carsale.CarSketch
import com.carai.app.ui.carsale.parseColor
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.ReorderableColumn
import com.carai.app.uikit.components.Text
import com.carai.app.core.util.moved
import com.carai.app.uikit.components.rememberKept
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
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

/**
 * 我的车库：正在看的那辆放大排在最上面，其余的每辆一行，按车辆、订单、心愿单分组。
 * 参数 selected 是正在看的车位；点一辆车或一张订单，把它的 key 交回爱车页
 */
@Page(Pages.CAR_BAYS)
internal class CarBaysPage : AppPage() {
    @Composable
    override fun Content() {
        val garage by graph.carApi.garage.collectAsState(graph.carApi.garageNow)
        val vehicles by graph.vehicles.garage.collectAsState()
        val orders by graph.carSale.orders.waiting.collectAsState()
        val wishes by graph.carSale.wishes.items.collectAsState()
        val models = rememberKept(graph.carSale.models).value.orEmpty()
        val showroom = remember { graph.remoteConfig[Flags.CAR_SHOWROOM] }
        // 页面被系统回收后单独恢复时，车和订单都还没加载
        LaunchedEffect(Unit) { graph.carApi.ensureLoaded(); graph.carSale.orders.ensure() }
        val slots = carSlots(garage, orders)
        val selected = slots.firstOrNull { it.key == params.optString("selected") } ?: slots.preferred(garage)
        val car: (CarSlot.Owned) -> Vehicle? = { s -> vehicles.vehicles.firstOrNull { it.vin == s.vin } }
        var sorting by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("car_home_garage"), topInset)
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 24).dp)) {
                if (selected != null) item(key = "selected") { Selected(selected, (selected as? CarSlot.Owned)?.let(car)) }
                val mine = vehicles.vehicles
                val cars = slots.filterIsInstance<CarSlot.Owned>().filter { it != selected }
                if (cars.isNotEmpty() && sorting) item(key = "sorting") {
                    GroupTitle(i18n("car_home_sort_hint"), i18n("ui_done"), arrow = false) { sorting = false }
                    ReorderableColumn(mine, { it.vin }, { from, to -> graph.vehicles.reorder(mine.moved(from, to).map { it.vin }) }, Modifier.clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) { v, handle, _ ->
                        Row(Modifier.fillMaxWidth().background(AppColors.cardBg).height(76.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            LineArt { VehicleArt(v) }
                            LineText(v.name, v.subtitle(), Modifier.weight(1f))
                            Box(handle.a11y(i18n("car_home_sort_handle", v.name)).size(AppDimens.touchTarget), contentAlignment = Alignment.Center) { AppIcon(AppIcons.MENU, tint = AppColors.textSecondary) }
                        }
                    }
                }
                else if (cars.isNotEmpty()) item(key = "cars") {
                    Group(i18n("common_my_vehicles"), cars, i18n("car_home_sort"), arrow = false, onMore = { sorting = true }) { s -> car(s).let { v -> Line(s.name, v.subtitle(), "", { VehicleArt(v) }) { Router.back(s.key) } } }
                }
                val waiting = slots.filterIsInstance<CarSlot.Waiting>().filter { it != selected }
                if (waiting.isNotEmpty()) item(key = "orders") {
                    Group(i18n("car_home_orders"), waiting) { s ->
                        val o = s.order
                        val urgent = o.urgent
                        Line(o.modelName, if (o.deliveryText.isEmpty()) o.stage.title else i18n("car_sale_share_time", o.deliveryText), urgent?.title ?: o.stage.title, { CarSketch(o.sketchUrl, o.imageUrl, o.painted) }, urgent != null) { Router.back(s.key) }
                    }
                }
                val saved = wishes.mapNotNull { w -> models.findModel(w.config.modelId)?.let { m -> Triple(w, m, m.quote(w.config)) } }
                if (saved.isNotEmpty()) item(key = "wishes") {
                    Group(i18n("car_sale_wish"), saved.take(MAX_WISHES), i18n("car_home_all", wishes.size), onMore = { Router.push(Pages.CAR_WISHES) }) { (_, m, quote) ->
                        Line(m.name, quote.summary, carPrice(quote.totalCents), { AppImage(quote.paint?.imageUrl, Modifier.fillMaxSize(), ContentScale.Fit, placeholder = Color.Transparent) }) { Router.push(Pages.CAR_WISHES) }
                    }
                }
                item(key = "manage") {
                    CellGroup(modifier = Modifier.padding(top = 20.dp)) {
                        if (showroom) ListItem(i18n("car_home_shop"), icon = AppIcons.ADD, onClick = { Router.push(Pages.CAR_MODEL) })
                        ListItem(i18n("car_home_bind_owned"), icon = AppIcons.LINK, onClick = { Router.push(Pages.BIND_VEHICLE) })
                        ListItem(i18n("car_manage_vehicles"), icon = AppIcons.SETTINGS, onClick = { Router.push(Pages.GARAGE) })
                    }
                }
            }
        }
    }
}

private const val MAX_WISHES = 3

private fun Vehicle?.subtitle() = listOfNotNull(this?.model, this?.plate).filter { it.isNotEmpty() }.joinToString(" · ")

/** 正在看的那辆：深色大卡，一眼能看出来 */
@Composable
private fun Selected(slot: CarSlot, vehicle: Vehicle?) = OnPicture(dark = true) {
    val order = (slot as? CarSlot.Waiting)?.order
    val name = order?.modelName ?: (slot as? CarSlot.Owned)?.name.orEmpty()
    val tint = order?.let { parseColor(it.tint) } ?: AppColors.track
    Box(
        Modifier.a11y("$name ${i18n("car_home_current")}", selected = true).pressable { Router.back(slot.key) }.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(AppColors.cardBg).background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0f), tint))),
    ) {
        Column(Modifier.fillMaxWidth(0.58f).heightIn(min = 148.dp).padding(18.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, color = AppColors.textPrimary, fontSize = AppFonts.title * 1.1f, fontWeight = FontWeight.Bold)
            HintText(order?.configBrief ?: vehicle.subtitle(), maxLines = 2)
            if (order != null && order.deliveryText.isNotEmpty()) HintText(i18n("car_sale_share_time", order.deliveryText))
        }
        Box(Modifier.align(Alignment.BottomEnd).fillMaxWidth(0.6f).padding(end = 10.dp, bottom = 12.dp)) { if (order != null) CarSketch(order.sketchUrl, order.imageUrl, order.painted, Modifier.fillMaxWidth()) else VehicleArt(vehicle) }
        Row(Modifier.align(Alignment.TopEnd).padding(14.dp).clip(RoundedCornerShape(13.dp)).background(AppColors.textPrimary).padding(horizontal = 9.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            AppIcon(AppIcons.CHECK, size = 13.dp, tint = AppColors.pageBg)
            Text(i18n("car_home_current"), color = AppColors.pageBg, fontSize = AppFonts.tiny, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun <T> Group(title: String, items: List<T>, more: String = "", arrow: Boolean = true, onMore: () -> Unit = {}, line: @Composable (T) -> Unit) {
    GroupTitle(title, more, arrow, onMore)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) {
        items.forEachIndexed { i, item -> if (i > 0) AppDivider(Modifier.padding(start = 118.dp)); line(item) }
    }
}

@Composable
private fun GroupTitle(title: String, more: String, arrow: Boolean, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = AppDimens.space3, start = 6.dp, end = 2.dp).heightIn(min = AppDimens.touchTarget), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = AppColors.textSecondary, fontSize = AppFonts.body, fontWeight = FontWeight.SemiBold)
        if (more.isNotEmpty()) Row(Modifier.throttleClick(onClick = onMore).heightIn(min = AppDimens.touchTarget).padding(horizontal = AppDimens.space1), verticalAlignment = Alignment.CenterVertically) {
            if (arrow) HintText(more) else Text(more, color = AppColors.textPrimary, fontSize = AppFonts.caption)
            if (arrow) AppIcon(AppIcons.ARROW_RIGHT, size = 14.dp, tint = AppColors.textSecondary)
        }
    }
}

@Composable
private fun Line(name: String, hint: String, value: String, art: @Composable () -> Unit, urgent: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.throttleClick(onClick = onClick).fillMaxWidth().heightIn(min = 76.dp).padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        LineArt(art)
        LineText(name, hint, Modifier.weight(1f))
        if (value.isNotEmpty()) Text(value, color = if (urgent) AppColors.warning else AppColors.textSecondary, fontSize = AppFonts.caption, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun LineArt(art: @Composable () -> Unit) { Box(Modifier.width(92.dp).height(37.dp), contentAlignment = Alignment.Center) { art() } }

@Composable
private fun LineText(name: String, hint: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(name, color = AppColors.textPrimary, fontSize = AppFonts.subtitle, fontWeight = FontWeight.SemiBold, maxLines = 1)
        HintText(hint, maxLines = 1)
    }
}
