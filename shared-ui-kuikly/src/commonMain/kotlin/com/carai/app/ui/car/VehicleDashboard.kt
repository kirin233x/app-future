package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.util.Formats
import com.carai.app.core.window.WindowInfo
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.Freshness
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleAbility
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.allows
import com.carai.app.domain.vehicle.expired
import com.carai.app.domain.vehicle.freshness
import com.carai.app.domain.vehicle.livery.openParts
import com.carai.app.domain.vehicle.reportedAt
import com.carai.app.domain.vehicle.supports
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.common.rememberNow
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.Skeleton
import com.carai.app.uikit.components.SkeletonAvatar
import com.carai.app.uikit.components.SkeletonBlock
import com.carai.app.uikit.components.SplitLayout
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.Reveal
import com.carai.app.uikit.motion.RevealFrom
import com.carai.app.uikit.motion.rememberRevealGroup
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.util.rememberSafeScope
import kotlinx.coroutines.launch
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 爱车面板：续航与车辆 → 快捷控车 → 空调和位置 → 用车功能 → 胎压。
 * [header] 是给顶栏留的位置，顶栏由 [CarTab] 盖在最上面
 */
@Composable
internal fun VehicleDashboard(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus?, error: AppError?, insets: MainInsets, header: @Composable () -> Unit, notice: (@Composable () -> Unit)?, refreshing: Boolean, onRefresh: () -> Unit) {
    val now = rememberNow(graph)
    val car = rememberCarScene()
    // 换到一辆还没有车况的车时 3D 画面留着，只有下面的内容先占位
    var staged by remember { mutableStateOf(false) }
    if (status != null) staged = true
    if ((status != null || staged && error == null) && !vehicle.expired(now) && !car.broken) {
        CarDashboard(graph, vehicle, status, now, car, insets, header, notice, refreshing, onRefresh)
        return
    }
    Column(Modifier.fillMaxSize().padding(top = insets.top.dp)) {
        header()
        when {
            vehicle.expired(now) -> EmptyView(i18n("vehicle_access_expired"), icon = AppIcons.KEY) { HintText(i18n("car_access_expired_hint", vehicle.ownerName)) }
            status == null -> StateView(error?.let { LoadState.Error(it) } ?: LoadState.Loading, onRetry = onRefresh, loading = { DashboardSkeleton() }) {}
            else -> FlatDashboard(graph, vehicle, status, now, insets.bottom, notice, refreshing, onRefresh)
        }
    }
}

/** 有 3D 车的样子：续航、电量盖在画面上 */
@Composable
private fun CarDashboard(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus?, now: Long, car: CarScene, insets: MainInsets, header: @Composable () -> Unit, notice: (@Composable () -> Unit)?, refreshing: Boolean, onRefresh: () -> Unit) {
    val list = rememberLazyListState()
    TabBarScrollEffect(list)
    var shown by remember { mutableStateOf(vehicle.vin) }
    // 换车时回到最上面，看得到车开进来
    LaunchedEffect(vehicle.vin) { if (vehicle.vin != shown) { shown = vehicle.vin; list.scrollToItem(0) } }
    CarStagePage(
        list, insets.top, insets.bottom.dp, headroom = 96.dp * AppFonts.scale, refreshing = refreshing, onRefresh = onRefresh,
        header = { Box(Modifier.padding(top = insets.top.dp)) { header() } },
        scene = { area -> CarStage(vehicle.vin, car, status?.openParts(now).orEmpty(), yaw = 50f, distance = 6.6f * area.zoomOut, modifier = Modifier.fillMaxSize().centerCarBelow(area.top)) },
        overlay = { area ->
            if (status == null) return@CarStagePage
            FadeOnScroll(area, Modifier.fillMaxWidth()) {
                val sides = if (area.split) PaddingValues(start = 24.dp, end = 24.dp) else readablePadding()
                Column(Modifier.fillMaxWidth().padding(sides).padding(top = area.header + AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                    key(vehicle.vin) { Reveal(from = RevealFrom.FADE) { EnergySummary(status, now) } }
                    AlertTags(graph, status, now, Modifier.align(Alignment.End))
                }
            }
            RefreshHint(graph, status, now, Modifier.align(Alignment.BottomCenter).padding(bottom = AppDimens.space2), onRefresh)
        },
        cards = if (status == null) ({ card("loading") { ControlsSkeleton() } }) else dashboardCards(graph, vehicle, status, now, list, notice),
    )
}

/** 显示不了 3D 时的样子：车图排在列表里 */
@Composable
private fun FlatDashboard(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, now: Long, bottom: Float, notice: (@Composable () -> Unit)?, refreshing: Boolean, onRefresh: () -> Unit) {
    val list = rememberLazyListState()
    TabBarScrollEffect(list)
    // 宽屏：车辆与续航固定在左，操作和数据在右侧滚动
    val split = LocalWindowInfo.current.canSplit
    // 折叠后 hero 插到列表最前面，列表会停在原来那项上，看起来像少了一块
    LaunchedEffect(split) { if (!split && list.firstVisibleItemIndex <= 1) list.scrollToItem(0) }
    SplitLayout(!split, Modifier.fillMaxSize(), ratio = 0.5f, twoPaneMinWidth = WindowInfo.SPLIT_MIN_WIDTH.dp, list = {
        if (split) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 24.dp, end = 12.dp, bottom = bottom.dp)) { item { FlatHero(graph, vehicle, status, now, onRefresh) } }
    }, detail = {
        val cards = dashboardCards(graph, vehicle, status, now, list, notice)
        if (split) CardColumn(list, PaddingValues(start = 12.dp, end = 24.dp), bottom.dp, top = AppDimens.space2, refreshing = refreshing, onRefresh = onRefresh, cards = cards)
        else {
            val sides = readablePadding()
            CardColumn(list, sides, bottom.dp, hero = { Box(Modifier.padding(sides)) { FlatHero(graph, vehicle, status, now, onRefresh) } }, refreshing = refreshing, onRefresh = onRefresh, cards = cards)
        }
    })
}

/** 操作和数据的卡片。控车都在这里完成，不用再进一页 */
@Composable
private fun dashboardCards(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, now: Long, list: LazyListState, orderNotice: (@Composable () -> Unit)?): CardScope.() -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope("car_menu")
    // 换了车，卡片重新依次出现
    val entry = key(vehicle.vin) { rememberRevealGroup() }
    val notice by graph.car.unlockNotice.notice.collectAsState()
    // 提醒插在按钮上面，列表会停在原来那张卡片上，不滚回去就看不到
    LaunchedEffect(notice) { if (notice != null && list.firstVisibleItemIndex > 0) list.animateScrollToItem(0) }
    return {
        orderNotice?.let { card("order_notice") { it() } }
        notice?.let { card("unlock_notice") { UnlockNoticeCard(graph, it) } }
        card("controls") {
            key(vehicle.vin) { Reveal(index = 1, group = entry) {
                AppCard(i18n("car_quick_controls"), action = i18n("car_control_history"), onAction = { Router.push(Pages.CONTROL_RECORDS) }) {
                    VehicleControls(graph, status, vehicleControls(vehicle), now)
                    if (status.driving && status.freshness(StatusPart.MOTION, now) == Freshness.LIVE) HintText(i18n("car_driving_hint"))
                }
            } }
        }
        card("cards") { key(vehicle.vin) { Reveal(index = 2, group = entry) { VehicleCards(graph, vehicle, status, now) } } }
        card("entries") {
            val mileage = status.odometerKm.takeIf { status.reportedAt(StatusPart.MILEAGE) != null }?.let { i18n("car_mileage_at", Formats.mileage(it)) }
            val sharedBy = if (vehicle.borrowed) i18n("car_shared_by_until", vehicle.ownerName, accessTerm(vehicle, now)) else null
            AppCard(i18n("car_your_car"), subtitle = listOfNotNull(mileage, sharedBy).joinToString(" · ").ifEmpty { null }, action = i18n("common_more"), onAction = { scope.launch { showVehicleMenu(graph, overlay, vehicle) } }) {
                EntryGrid(vehicleEntries(vehicle, now)) { Router.push(it.key) }
            }
        }
        card("tires") { key(vehicle.vin) { Reveal(index = 3, group = entry) { TireInfo(status, now) } } }
    }
}

/** 当前车能用的功能，key 是页面名。被授权的车只显示车主允许的 */
private fun vehicleEntries(vehicle: Vehicle, now: Long): List<EntryItem> = listOfNotNull(
    EntryItem(Pages.SCENES, i18n("common_scenes"), AppIcons.LAYERS).takeIf { vehicle.allows(SharePermission.CONTROL, now) },
    EntryItem(Pages.CHARGE_SETTINGS, i18n("car_charging"), AppIcons.BATTERY_CHARGING).takeIf { vehicle.allows(SharePermission.CHARGE, now) && vehicle.supports(VehicleAbility.CHARGE_SETTINGS) },
    EntryItem(Pages.CHARGING_HISTORY, i18n("car_energy"), AppIcons.CHARGE).takeIf { vehicle.allows(SharePermission.RECORDS, now) },
    EntryItem(Pages.TRIPS, i18n("common_trips"), AppIcons.ROUTE).takeIf { vehicle.allows(SharePermission.RECORDS, now) },
    EntryItem(Pages.DRIVING_REPORT, i18n("car_report"), AppIcons.CHART).takeIf { vehicle.allows(SharePermission.RECORDS, now) },
    EntryItem(Pages.SENTRY_EVENTS, i18n("car_sentry"), AppIcons.SHIELD).takeIf { vehicle.allows(SharePermission.RECORDS, now) && vehicle.supports(VehicleFeature.SENTRY) },
    EntryItem(Pages.VEHICLE_SHARES, i18n("car_sharing"), AppIcons.KEY).takeUnless { vehicle.borrowed },
    EntryItem(Pages.SOFTWARE_UPDATE, i18n("car_updates"), AppIcons.DOWNLOAD).takeUnless { vehicle.borrowed },
)

/** 续航 + 车辆图 */
@Composable
private fun FlatHero(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, now: Long, onRefresh: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        EnergySummary(status, now)
        key(vehicle.vin) { Reveal(from = RevealFrom.END) { VehicleArt(vehicle, status, now, Modifier.padding(horizontal = AppDimens.space2, vertical = AppDimens.space4)) } }
        RefreshHint(graph, status, now, Modifier.align(Alignment.CenterHorizontally), onRefresh)
    }
}

/** 车的样子：优先用这辆车自己的图，没有、下载不到或图片坏了时用自绘的插画 */
@Composable
internal fun VehicleArt(vehicle: Vehicle?, status: VehicleStatus, now: Long, modifier: Modifier = Modifier) {
    val art: @Composable () -> Unit = { CarSideArt(Modifier.fillMaxWidth().then(modifier), lightsOn = !status.locked && status.freshness(StatusPart.DOORS, now) == Freshness.LIVE) }
    // 没有图时按插画的高度排，不留 16:9 的空白
    if (vehicle == null || vehicle.imageUrl.isEmpty()) art()
    else AppImage(vehicle.imageUrl, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = RoundedCornerShape(AppDimens.radiusCard), placeholder = Color.Transparent, fallback = art)
}

/** 首次加载占位，轮廓与 [VehicleDashboard] 一致，避免内容出来时跳动 */
@Composable
internal fun DashboardSkeleton() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
        AppCard {
            Skeleton(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                    SkeletonBlock(Modifier.width(140.dp).height(40.dp))
                    SkeletonBlock(Modifier.fillMaxWidth().height(6.dp))
                    SkeletonBlock(Modifier.fillMaxWidth().height(110.dp), RoundedCornerShape(AppDimens.radiusCard))
                }
            }
        }
        ControlsSkeleton()
    }
}

@Composable
private fun ControlsSkeleton() {
    AppCard {
        Skeleton(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space5)) {
                repeat(2) {
                    Row(Modifier.fillMaxWidth()) {
                        repeat(4) { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { SkeletonAvatar(56.dp) } }
                    }
                }
            }
        }
    }
}
