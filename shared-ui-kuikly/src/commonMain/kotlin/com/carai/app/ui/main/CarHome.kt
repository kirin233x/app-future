package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.time.DateTimes
import com.carai.app.core.result.AppError
import com.carai.app.core.result.onFailure
import com.carai.app.domain.AppGraph
import com.carai.app.domain.carsale.CarOrder
import com.carai.app.domain.carsale.CarSlot
import com.carai.app.domain.carsale.carSlots
import com.carai.app.domain.carsale.preferred
import com.carai.app.domain.carsale.shownIn
import com.carai.app.domain.config.Flags
import com.carai.app.domain.contract.ShowCurrentCar
import com.carai.app.ui.car.CarTab
import com.carai.app.ui.carsale.CarOrderNotice
import com.carai.app.ui.carsale.CarOrderView
import com.carai.app.ui.carsale.Showroom
import com.carai.app.ui.common.HeaderHeight
import com.carai.app.ui.common.LocalAssistantAnchor
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.common.MeAvatar
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppGuide
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.GuideStep
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.LocalTabActive
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.overlay.overlayAnchor
import com.carai.app.uikit.components.overlay.rememberOverlayAnchor
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.Reveal
import com.carai.app.uikit.motion.RevealFrom
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.KeepAlive
import com.carai.app.uikit.util.LightStatusBar
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.rememberPageVisible
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * 爱车页的外框：顶部一行字是「车位」（开着的车、在等的车、选车），下面是选中那个的内容。
 * 打开时先看现在开的车，没有车看订单；规则在 domain 的 `carSlots`。「选车」是单独的全屏页，都没有的人在这里直接看到它
 * @param onDark 内容是深色的（订单、海报）时，底部导航跟着换颜色
 */
@Composable
internal fun CarHome(graph: AppGraph, insets: MainInsets, onDark: (Boolean) -> Unit) {
    val session by graph.sessionManager.state.collectAsState()
    // 不用账号 id：同一个账号重新登录时车库也清空了，要重新拉
    val loginId = session?.loginId
    val garage by graph.carApi.garage.collectAsState(graph.carApi.garageNow)
    val orders by graph.carSale.orders.waiting.collectAsState()
    val showroom by remember { graph.remoteConfig.flow(Flags.CAR_SHOWROOM) }.collectAsState(graph.remoteConfig[Flags.CAR_SHOWROOM])
    var error by remember(loginId) { mutableStateOf<AppError?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var picked by remember(loginId) { mutableStateOf<String?>(null) }
    val scope = rememberSafeScope("car_home")

    LaunchedEffect(loginId, attempt) {
        if (loginId == null) return@LaunchedEffect
        error = null
        graph.vehicles.refresh().onFailure { error = it }
    }
    // 已经有的直接用；去网页付了款再回来才会重新请求，见 CarOrders.expire
    val visible = rememberPageVisible()
    LaunchedEffect(loginId, visible) { if (visible) graph.carSale.orders.ensure() }
    LaunchedEffect(Unit) { graph.core.events.events<ShowCurrentCar>().collect { picked = null } }

    val loading = session != null && !garage.loaded
    val slots = if (loading) emptyList() else carSlots(garage, orders, showroom)
    // 选中的车换成了另一辆（在车库页切的、解绑了），看的还是「现在开的车」
    val slot = slots.firstOrNull { it.key == picked && it !is CarSlot.Owned } ?: slots.preferred(garage)
    val select: (CarSlot) -> Unit = {
        graph.core.tracker.click("car_slot", mapOf("type" to it.key.substringBefore(':')))
        if (it == CarSlot.Showroom) Router.push(Pages.CAR_MODEL)
        else {
            if (it is CarSlot.Owned) graph.vehicles.select(it.vin)
            picked = it.key
        }
    }

    val tabActive = LocalTabActive.current
    var posterDark by remember { mutableStateOf(false) }
    val dark = slot is CarSlot.Waiting || slot == CarSlot.Showroom && posterDark
    LaunchedEffect(dark) { onDark(dark) }
    LightStatusBar(dark && tabActive.value)

    val header = @Composable {
        SlotHeader(graph, slots.shownIn(MAX_SLOTS, slot?.key, garage.current?.vin), slot, onSelect = select) {
            scope.launch {
                val key = Router.pushForResult<String>(Pages.CAR_BAYS, mapOf("selected" to slot?.key)) ?: return@launch
                slots.firstOrNull { it.key == key }?.let(select)
            }
        }
    }
    // 没登录又没有选车、还在加载、加载失败，都由车况页自己显示
    val ownCar = slot == null || slot is CarSlot.Owned
    var carShown by remember(loginId) { mutableStateOf(false) }
    if (ownCar) carShown = true
    val shown by rememberUpdatedState(ownCar)
    val carActive = remember(tabActive) { derivedStateOf { tabActive.value && shown } }
    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        // 看订单时车况页留着：3D 车重新加载要好几秒
        if (carShown) KeepAlive(carActive) {
            val urgent = orders.firstOrNull { it.urgent != null }
            CarTab(graph, insets, error, onRetry = { attempt++ }, header, notice = urgent?.let { o -> { CarOrderNotice(o, o.urgent!!, graph.carSale.orders::expire) } })
        }
        when (slot) {
            is CarSlot.Waiting -> key(slot.key) { Reveal(from = RevealFrom.FADE) { OrderSlot(graph, slot.order, insets, header) } }
            CarSlot.Showroom -> Reveal(from = RevealFrom.FADE) { Showroom(graph, insets.top, insets.bottom, onDark = { posterDark = it }) { header() } }
            else -> Unit
        }
    }
}

@Composable
private fun OrderSlot(graph: AppGraph, order: CarOrder, insets: MainInsets, header: @Composable () -> Unit) {
    val scope = rememberSafeScope("car_order")
    val overlay = LocalOverlay.current
    var refreshing by remember { mutableStateOf(false) }
    CarOrderView(order, order.daysLeft(DateTimes.today(clock = graph.core.clock)), insets.top, insets.bottom, refreshing, onLeave = graph.carSale.orders::expire, header = header, onRefresh = {
        scope.launch {
            refreshing = true
            graph.carSale.orders.refresh().onFailure(overlay::showError)
            refreshing = false
        }
    })
}

/** 顶部最多放几辆车，再多的在车库里 */
private const val MAX_SLOTS = 3

/** 一行字：头像、车位、车库。没有底色，颜色跟随所在的画面 */
@Composable
private fun SlotHeader(graph: AppGraph, slots: List<CarSlot>, selected: CarSlot?, onSelect: (CarSlot) -> Unit, onGarage: () -> Unit) {
    val names = rememberOverlayAnchor()
    val me = rememberOverlayAnchor()
    val assistant = LocalAssistantAnchor.current
    val status by graph.vehicles.status.collectAsState()
    AppGuide(
        "car.header", ready = status != null && selected is CarSlot.Owned,
        steps = listOfNotNull(
            GuideStep(names, i18n("car_guide_slots"), i18n("car_guide_slots_hint")),
            GuideStep(me, i18n("main_me"), i18n("car_guide_me_hint")),
            assistant?.let { GuideStep(it, i18n("common_assistant"), i18n("car_guide_assistant_hint")) },
        ),
        version = 3,
    )
    Row(Modifier.fillMaxWidth().height(HeaderHeight).padding(start = 10.dp, end = AppDimens.space1), verticalAlignment = Alignment.CenterVertically) {
        MeAvatar(graph, Modifier.overlayAnchor(me))
        Box(Modifier.weight(1f)) {
            LazyRow(Modifier.overlayAnchor(names)) {
                items(slots, key = { it.key }) { slot -> SlotName(slot, slot.key == selected?.key) { onSelect(slot) } }
            }
        }
        if (selected is CarSlot.Waiting) AppIconButton(AppIcons.SHARE, i18n("car_sale_share_order"), tint = AppColors.textPrimary) { Router.push(Pages.CAR_ORDER_SHARE, mapOf("id" to selected.order.id)) }
        if (selected == CarSlot.Showroom) AppIconButton(AppIcons.HEART, i18n("car_sale_wish"), tint = AppColors.textPrimary) { Router.push(Pages.CAR_WISHES) }
        when {
            slots.any { it !is CarSlot.Showroom } -> AppIconButton(AppIcons.GARAGE, i18n("car_home_garage"), tint = AppColors.textPrimary, onClick = onGarage)
            slots.isNotEmpty() -> Box(Modifier.throttleClick { Router.push(Pages.BIND_VEHICLE) }.height(AppDimens.touchTarget).padding(horizontal = AppDimens.space3), contentAlignment = Alignment.Center) {
                Text(i18n("car_home_bind"), color = AppColors.textPrimary, fontSize = AppFonts.caption)
            }
        }
    }
}

@Composable
private fun SlotName(slot: CarSlot, selected: Boolean, onClick: () -> Unit) {
    val name = when (slot) {
        is CarSlot.Owned -> slot.name
        is CarSlot.Waiting -> slot.order.modelName
        CarSlot.Showroom -> i18n("car_sale")
    }
    val urgent = slot is CarSlot.Waiting && slot.order.urgent != null
    Box(
        Modifier.a11y(if (urgent) i18n("car_home_has_todo", name) else name, selected = selected).plainClick(onClick = onClick)
            .height(AppDimens.touchTarget).padding(horizontal = AppDimens.space2),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name, Modifier.widthIn(max = 132.dp), color = if (selected) AppColors.textPrimary else AppColors.textSecondary,
            fontSize = AppFonts.title, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (urgent) Box(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = 10.dp).size(6.dp).background(AppColors.danger, CircleShape))
    }
}
