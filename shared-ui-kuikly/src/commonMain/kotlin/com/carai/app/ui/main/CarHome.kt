package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.carai.app.domain.carsale.selectedFirst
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
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.KeepAlivePages
import com.carai.app.uikit.util.KeepFresh
import com.carai.app.uikit.util.LightStatusBar
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.rememberPageVisible
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * 爱车页的外框。顶部固定两项「爱车 / 购车」，车再多也不会挤；爱车下面一行是正在看的那辆，点开是横划卡（见 [SwitcherPanel]）。
 * 打开时先看现在开的车，没有车看订单，都没有就看购车；规则在 domain 的 `carSlots`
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
    // null 表示没点过：有车或订单时看爱车，都没有时看购车
    var shopping by remember(loginId) { mutableStateOf<Boolean?>(null) }
    var switching by remember(loginId) { mutableStateOf(false) }
    val scope = rememberSafeScope("car_home")

    LaunchedEffect(loginId, attempt) {
        if (loginId == null) return@LaunchedEffect
        error = null
        graph.vehicles.refresh().onFailure { error = it }
    }
    // 已经有的直接用；去网页付了款再回来才会重新请求，见 CarOrders.expire
    val visible = rememberPageVisible()
    LaunchedEffect(loginId, visible) { if (visible) graph.carSale.orders.ensure() }
    LaunchedEffect(Unit) { graph.core.events.events<ShowCurrentCar>().collect { picked = null; shopping = null; switching = false } }

    val urgent = orders.firstOrNull { it.urgent != null }
    val carPage = HomePage(CAR_PAGE) { frame ->
        // 没有车、还在加载、加载失败，都由车况页自己显示
        CarTab(graph, frame.insets, error, onRetry = { attempt++ }, frame.headerHeight, frame.header, notice = urgent?.let { o -> { CarOrderNotice(o, o.urgent!!, graph.carSale.orders::expire) } })
    }
    val loading = session != null && !garage.loaded
    val order = if (loading) emptyList() else carSlots(garage, orders)
    val slots = order.mapNotNull { slot ->
        key(slot.key) {
            when (slot) {
                is CarSlot.Owned -> vehicleSlot(graph, slot, carPage)
                is CarSlot.Waiting -> orderSlot(slot) { o, frame -> OrderSlotPage(graph, o, frame) }
                else -> null
            }
        }
    }
    // 选中的车换成了另一辆（在车库页切的、解绑了），看的还是「现在开的车」
    val current = order.firstOrNull { it.key == picked && it !is CarSlot.Owned } ?: order.preferred(garage)
    val slot = slots.firstOrNull { it.slot == current }
    val shop = showroom && (shopping ?: (!loading && slots.isEmpty()))
    val select: (CarSlot) -> Unit = {
        graph.core.tracker.click("car_slot", mapOf("type" to it.key.substringBefore(':')))
        if (it is CarSlot.Owned) graph.vehicles.select(it.vin)
        picked = it.key
        shopping = false
        switching = false
    }

    val tabActive = LocalTabActive.current
    LaunchedEffect(tabActive.value) { if (!tabActive.value) switching = false }
    var posterDark by remember { mutableStateOf(true) }
    val shopPage = HomePage(SHOP_PAGE, posterDark) { frame -> Showroom(graph, frame.insets.top, frame.insets.bottom, onDark = { posterDark = it }) { frame.header() } }
    val page = if (shop) shopPage else slot?.page ?: carPage
    LaunchedEffect(page.dark) { onDark(page.dark) }
    LightStatusBar(page.dark && tabActive.value)

    // 只放在看得见的页面里：留着的页面不用画顶栏，新功能引导也不会指到看不见的位置
    val header = @Composable {
        Column(Modifier.fillMaxWidth()) {
            HomeHeader(graph, shop, showroom, slot, badge = shop && urgent != null, onShop = { shopping = it; switching = false }) {
                scope.launch {
                    val key = Router.pushForResult<String>(Pages.CAR_BAYS, mapOf("selected" to slot?.slot?.key)) ?: return@launch
                    slots.firstOrNull { it.slot.key == key }?.let { select(it.slot) }
                }
            }
            if (!shop && slot != null) SlotName(slot, slots.size > 1, switching, slots.any { it.alert != null && it !== slot }) { switching = !switching }
        }
    }
    val slotHeader = if (slot == null) HeaderHeight else HeaderHeight + NameHeight
    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        val pages = (listOf(carPage) + slots.map { it.page } + shopPage).distinctBy { it.key }
        KeepAlivePages(page, pages, { it.key }) { p ->
            val height = if (p.key == SHOP_PAGE) HeaderHeight else slotHeader
            p.content(HomeFrame(insets, height) { if (LocalTabActive.current.value) header() else Box(Modifier.fillMaxWidth().height(height)) })
        }
        if (switching && !shop && slot != null) {
            val cards = order.selectedFirst(slot.slot.key).mapNotNull { s -> slots.firstOrNull { it.slot == s } }
            OnPicture(page.dark || AppColors.isDark) { SwitcherPanel(cards, slot, insets.top, { select(it.slot) }, { switching = false }, header) }
        }
    }
}

private const val CAR_PAGE = "car"
private const val SHOP_PAGE = "shop"

/** 整车订单多久静默更新一次 */
private const val ORDER_FRESH_MS = 5 * 60_000L

@Composable
private fun OrderSlotPage(graph: AppGraph, order: CarOrder, frame: HomeFrame) {
    val scope = rememberSafeScope("car_order")
    val overlay = LocalOverlay.current
    var refreshing by remember { mutableStateOf(false) }
    KeepFresh(ORDER_FRESH_MS) { graph.carSale.orders.freshen(ORDER_FRESH_MS) }
    CarOrderView(
        order, order.daysLeft(DateTimes.today(clock = graph.core.clock)), frame.insets.top, frame.insets.bottom, refreshing,
        onLeave = graph.carSale.orders::expire, headerHeight = frame.headerHeight, header = frame.header,
        onRefresh = {
            scope.launch {
                refreshing = true
                graph.carSale.orders.refresh().onFailure(overlay::showError)
                refreshing = false
            }
        },
    )
}

/** 头像、「爱车 / 购车」、车库。没有底色，颜色跟随所在的画面；[badge] 在「爱车」上点一个红点 */
@Composable
private fun HomeHeader(graph: AppGraph, shop: Boolean, showroom: Boolean, slot: HomeSlot?, badge: Boolean, onShop: (Boolean) -> Unit, onGarage: () -> Unit) {
    val names = rememberOverlayAnchor()
    val me = rememberOverlayAnchor()
    val assistant = LocalAssistantAnchor.current
    val status by graph.vehicles.status.collectAsState()
    AppGuide(
        "car.header", ready = status != null && !shop && slot?.slot is CarSlot.Owned,
        steps = listOfNotNull(
            GuideStep(names, i18n("car_guide_slots"), i18n("car_guide_slots_hint")),
            GuideStep(me, i18n("main_me"), i18n("car_guide_me_hint")),
            assistant?.let { GuideStep(it, i18n("common_assistant"), i18n("car_guide_assistant_hint")) },
        ),
        version = 4,
    )
    Row(Modifier.fillMaxWidth().height(HeaderHeight).padding(start = 10.dp, end = AppDimens.space1), verticalAlignment = Alignment.CenterVertically) {
        MeAvatar(graph, Modifier.overlayAnchor(me))
        Row(Modifier.overlayAnchor(names)) {
            HomeTab(i18n("main_car"), !shop, badge) { onShop(false) }
            if (showroom) HomeTab(i18n("car_sale"), shop, false) { onShop(true) }
        }
        Box(Modifier.weight(1f))
        if (shop) AppIconButton(AppIcons.HEART, i18n("car_sale_wish"), tint = AppColors.textPrimary) { Router.push(Pages.CAR_WISHES) }
        else slot?.actions?.invoke()
        when {
            slot != null -> AppIconButton(AppIcons.GARAGE, i18n("car_home_garage"), tint = AppColors.textPrimary, onClick = onGarage)
            shop -> Box(Modifier.throttleClick { Router.push(Pages.BIND_VEHICLE) }.height(AppDimens.touchTarget).padding(horizontal = AppDimens.space3), contentAlignment = Alignment.Center) {
                Text(i18n("car_home_bind"), color = AppColors.textPrimary, fontSize = AppFonts.caption)
            }
        }
    }
}

@Composable
private fun HomeTab(name: String, selected: Boolean, badge: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.a11y(if (badge) i18n("car_home_has_todo", name) else name, selected = selected).plainClick(onClick = onClick).height(AppDimens.touchTarget).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(name, color = if (selected) AppColors.textPrimary else AppColors.textSecondary, fontSize = AppFonts.title * 1.1f, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
        if (badge) Box(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = 10.dp).size(6.dp).background(AppColors.danger, CircleShape))
    }
}
