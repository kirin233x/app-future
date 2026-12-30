package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.util.Formats
import com.carai.app.domain.AppGraph
import com.carai.app.domain.carsale.CarOrder
import com.carai.app.domain.carsale.CarOrderStage
import com.carai.app.domain.carsale.CarSlot
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.ui.car.CarSideArt
import com.carai.app.ui.carsale.ART_RATIO
import com.carai.app.ui.carsale.CarSketch
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.unit.Dp

/*
 * 爱车页能切换的东西：每一种是「一张卡 + 一个页面」。
 * 加一种（如家充桩）：数据实现 domain 的 CarSlot；这里写一个 xxxSlot() 返回 HomeSlot；在 CarHome 的列表里加上。
 * 横划卡、切换、保活、后台停止都由外框负责。页面自己只做两件事：数据放 KeptData，页面里用 KeepFresh 静默更新
 */

/** 页面能用的位置：[header] 是顶栏，不含状态栏，高 [headerHeight] */
@Immutable
internal class HomeFrame(val insets: MainInsets, val headerHeight: Dp, val header: @Composable () -> Unit)

/** 一个页面。[key] 相同的只有一份：几辆车共用一个，换车时 3D 车不重新加载 */
internal class HomePage(val key: String, val dark: Boolean = false, val content: @Composable (HomeFrame) -> Unit)

/**
 * 能切换的一项。[hint] 跟在名称后面；[alert] 不为空表示有事要办，会有红点
 * @param actions 正在看它时，顶栏右边多出来的按钮
 */
internal class HomeSlot(
    val slot: CarSlot, val title: String, val hint: String, val card: SlotCard, val page: HomePage,
    val alert: String? = null, val actions: @Composable () -> Unit = {},
)

/** 卡片上的内容：[value] 是最要紧的一项，[note] 是它的说明；[tint] 是选中时的底色 `#RRGGBB`；[art] 是右边的图 */
internal class SlotCard(val value: String, val note: String = "", val tint: String = "", val bar: SlotBar? = null, val art: @Composable () -> Unit)

/** 卡片底部的细条 */
internal sealed interface SlotBar {
    /** 走到第几步，从 0 开始 */
    data class Steps(val step: Int, val total: Int) : SlotBar
    data class Level(val percent: Int, val low: Boolean) : SlotBar
}

@Composable
internal fun vehicleSlot(graph: AppGraph, slot: CarSlot.Owned, page: HomePage): HomeSlot {
    val garage by graph.vehicles.garage.collectAsState()
    val now by graph.vehicles.status.collectAsState()
    val vehicle = garage.vehicles.firstOrNull { it.vin == slot.vin }
    val status = now?.takeIf { it.vin == slot.vin }
    return HomeSlot(slot, slot.name, vehicle?.plate.orEmpty(), vehicleCard(vehicle, status), page)
}

/** 只有正在开的车有实时车况，其他车显示车牌 */
private fun vehicleCard(vehicle: Vehicle?, status: VehicleStatus?): SlotCard {
    val art = @Composable { VehicleArt(vehicle) }
    if (status == null) return SlotCard(vehicle?.plate.orEmpty().ifEmpty { vehicle?.model.orEmpty() }, art = art)
    val lock = if (status.locked) i18n("car_locked") else i18n("car_not_locked")
    return SlotCard(Formats.mileage(status.rangeKm), lock, bar = SlotBar.Level(status.batteryPercent, status.batteryPercent <= LOW_BATTERY), art = art)
}

internal fun orderSlot(slot: CarSlot.Waiting, page: @Composable (CarOrder, HomeFrame) -> Unit): HomeSlot {
    val order = slot.order
    val card = SlotCard(
        order.deliveryText.ifEmpty { order.stage.title }, if (order.deliveryText.isEmpty()) "" else i18n("car_sale_delivery"), order.tint,
        order.step?.let { SlotBar.Steps(it, CarOrderStage.steps.size) },
    ) { CarSketch(order.sketchUrl, order.imageUrl, order.painted, Modifier.fillMaxWidth()) }
    return HomeSlot(slot, order.modelName, i18n("car_sale_order_title"), card, HomePage(slot.key, dark = true) { page(order, it) }, order.urgent?.title) {
        AppIconButton(AppIcons.SHARE, i18n("car_sale_share_order"), tint = AppColors.textPrimary) { Router.push(Pages.CAR_ORDER_SHARE, mapOf("id" to order.id)) }
    }
}

private const val LOW_BATTERY = 20

/** 这辆车的图，没有时画一辆通用的 */
@Composable
internal fun VehicleArt(vehicle: Vehicle?) {
    if (vehicle == null || vehicle.imageUrl.isEmpty()) CarSideArt(Modifier.fillMaxWidth())
    else AppImage(vehicle.imageUrl, Modifier.fillMaxWidth().aspectRatio(ART_RATIO), ContentScale.Fit, placeholder = Color.Transparent, fallback = { CarSideArt(Modifier.fillMaxWidth()) })
}
