package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.core.window.WindowInfo
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.Freshness
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.TirePressure
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleAbility
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.allows
import com.carai.app.domain.vehicle.expired
import com.carai.app.domain.vehicle.freshness
import com.carai.app.domain.vehicle.livery.openParts
import com.carai.app.domain.vehicle.place
import com.carai.app.domain.vehicle.reportedAt
import com.carai.app.domain.vehicle.supports
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.common.rememberMapLauncher
import com.carai.app.ui.common.rememberNow
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.ProgressBar
import com.carai.app.uikit.components.Skeleton
import com.carai.app.uikit.components.SkeletonAvatar
import com.carai.app.uikit.components.SkeletonBlock
import com.carai.app.uikit.components.SplitLayout
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.StatisticRow
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.TagSize
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.Reveal
import com.carai.app.uikit.motion.rememberRevealGroup
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.util.touchTarget
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.LazyListScope
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.onSizeChanged
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 爱车面板：续航与车辆 → 快捷控车 → 位置 → 胎压 → 行驶数据。
 * [header] 是车辆名那一行，3D 车能显示时盖在画面上
 */
@Composable
internal fun VehicleDashboard(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus?, error: AppError?, insets: MainInsets, header: @Composable () -> Unit, onRefresh: () -> Unit) {
    val now = rememberNow(graph)
    val car = rememberCarScene()
    if (status != null && !vehicle.expired(now) && !car.broken) {
        CarDashboard(graph, vehicle, status, now, car, insets, header, onRefresh)
        return
    }
    Column(Modifier.fillMaxSize().padding(top = insets.top.dp)) {
        header()
        when {
            vehicle.expired(now) -> EmptyView(i18n("vehicle_access_expired"), icon = AppIcons.KEY) { HintText(i18n("car_access_expired_hint", vehicle.ownerName)) }
            status == null -> StateView(error?.let { LoadState.Error(it) } ?: LoadState.Loading, onRetry = onRefresh, loading = { DashboardSkeleton() }) {}
            else -> FlatDashboard(graph, vehicle, status, now, insets.bottom, onRefresh)
        }
    }
}

/**
 * 有 3D 车的样子：画面从屏幕最上面铺下来，车辆名、续航、电量盖在上面。
 * 手指放在画面上是转车，放在别处是滚动页面；点一下车进控制页。
 */
@Composable
private fun CarDashboard(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, now: Long, car: CarScene, insets: MainInsets, header: @Composable () -> Unit, onRefresh: () -> Unit) {
    val window = LocalWindowInfo.current
    val density = LocalDensity.current
    val list = rememberLazyListState()
    TabBarScrollEffect(list)
    // 先按标准字号估一个，量到以后再改
    var headerHeight by remember { mutableStateOf((insets.top + 56).dp) }
    val split = window.canSplit
    val hero: @Composable (Modifier) -> Unit = { CarHero(graph, status, now, car, headerHeight, split, it, onRefresh) }
    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        // 宽屏：画面固定占左半边，操作和数据在右侧滚动
        SplitLayout(!split, Modifier.fillMaxSize(), ratio = 0.5f, twoPaneMinWidth = WindowInfo.SPLIT_MIN_WIDTH.dp, list = {
            if (split) hero(Modifier.fillMaxSize())
        }, detail = {
            if (split) DashboardList(graph, vehicle, status, now, list, PaddingValues(start = 12.dp, end = 24.dp), insets.bottom, Modifier.padding(top = headerHeight), top = AppDimens.space2)
            else {
                val height = (headerHeight + 96.dp * AppFonts.scale + CAR_SPACE.dp).coerceAtMost((window.heightDp * MAX_HERO).dp)
                DashboardList(graph, vehicle, status, now, list, readablePadding(), insets.bottom) { item(key = "hero") { hero(Modifier.fillMaxWidth().height(height)) } }
            }
        })
        Box(Modifier.fillMaxWidth().onSizeChanged { headerHeight = with(density) { it.height.toDp() } }) {
            // 往下滑时卡片会从车辆名下面经过，要有底色
            if (!split) Box(Modifier.matchParentSize().graphicsLayer {
                alpha = if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / HEADER_FADE.dp.toPx()).coerceIn(0f, 1f)
            }.background(AppColors.pageBg))
            Box(Modifier.padding(top = insets.top.dp)) { header() }
        }
    }
}

private const val CAR_SPACE = 250
private const val HEADER_FADE = 90
/** 画面最多占屏幕多高，剩下的地方留给手指滚动页面 */
private const val MAX_HERO = 0.6f

/** 3D 画面和盖在上面的续航、电量、更新时间。四周淡入页面底色，文字才看得清，也没有明显的边 */
@Composable
private fun CarHero(graph: AppGraph, status: VehicleStatus, now: Long, car: CarScene, top: Dp, split: Boolean, modifier: Modifier, onRefresh: () -> Unit) {
    val bg = AppColors.pageBg
    val clear = bg.copy(alpha = 0f)
    Box(modifier.clipToBounds()) {
        CarStage(car, status.openParts(now), yaw = 50f, distance = 6.6f, modifier = Modifier.fillMaxSize(), lift = 0.9f, sky = true) { Router.push(Pages.VEHICLE_CONTROL) }
        Box(Modifier.fillMaxWidth().height(top + 96.dp * AppFonts.scale + 40.dp).background(Brush.verticalGradient(listOf(bg.copy(alpha = 0.8f), clear))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(72.dp).background(Brush.verticalGradient(listOf(clear, bg))))
        if (split) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(48.dp).background(Brush.horizontalGradient(listOf(clear, bg))))
        val sides = if (split) PaddingValues(start = 24.dp, end = 24.dp) else readablePadding()
        Column(Modifier.fillMaxWidth().padding(sides).padding(top = top + AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) { EnergySummary(status, now) }
        RefreshHint(graph, status, now, Modifier.align(Alignment.BottomCenter).padding(bottom = AppDimens.space2), onRefresh)
    }
}

/** 显示不了 3D 时的样子：车图排在列表里 */
@Composable
private fun FlatDashboard(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, now: Long, bottom: Float, onRefresh: () -> Unit) {
    val list = rememberLazyListState()
    TabBarScrollEffect(list)
    // 宽屏：车辆与续航固定在左，操作和数据在右侧滚动
    val split = LocalWindowInfo.current.canSplit
    // 折叠后 hero 插到列表最前面，列表会停在原来那项上，看起来像少了一块
    LaunchedEffect(split) { if (!split && list.firstVisibleItemIndex <= 1) list.scrollToItem(0) }
    SplitLayout(!split, Modifier.fillMaxSize(), ratio = 0.5f, twoPaneMinWidth = WindowInfo.SPLIT_MIN_WIDTH.dp, list = {
        if (split) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 24.dp, end = 12.dp, bottom = bottom.dp)) { item { FlatHero(graph, vehicle, status, now, onRefresh) } }
    }, detail = {
        if (split) DashboardList(graph, vehicle, status, now, list, PaddingValues(start = 12.dp, end = 24.dp), bottom, top = AppDimens.space2)
        else {
            val sides = readablePadding()
            DashboardList(graph, vehicle, status, now, list, sides, bottom) { item(key = "hero") { Box(Modifier.padding(sides)) { FlatHero(graph, vehicle, status, now, onRefresh) } } }
        }
    })
}

/** 操作和数据的卡片，[hero] 是最前面的内容。[sides] 加在每张卡片上，[hero] 可以铺满整个宽度 */
@Composable
private fun DashboardList(
    graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, now: Long, list: LazyListState, sides: PaddingValues, bottom: Float,
    modifier: Modifier = Modifier, top: Dp = 0.dp, hero: LazyListScope.() -> Unit = {},
) {
    val navigateTo = rememberMapLauncher(graph, sendToCar = false)
    val entry = rememberRevealGroup()
    LazyColumn(
        modifier.fillMaxSize(), state = list,
        contentPadding = PaddingValues(top = top, bottom = bottom.dp),
        verticalArrangement = Arrangement.spacedBy(AppDimens.gap),
        // 只有几张卡片，全部留着：3D 画面滑出屏幕时不回收，滑回来不用重新加载
        beyondBoundsItemCount = 10,
    ) {
        fun card(key: String, content: @Composable () -> Unit) = item(key = key) { Box(Modifier.padding(sides)) { content() } }
        hero()
        card("controls") {
            Reveal(index = 1, group = entry) { AppCard(i18n("car_quick_controls"), action = i18n("common_all"), onAction = { Router.push(Pages.VEHICLE_CONTROL) }) { VehicleControls(graph, status, quickControls(vehicle), now) } }
        }
        card("entries") {
            AppCard(i18n("car_your_car"), subtitle = if (vehicle.borrowed) i18n("car_shared_by_until", vehicle.ownerName, accessTerm(vehicle, now)) else null) {
                EntryGrid(vehicleEntries(vehicle, now)) { Router.push(it.key) }
            }
        }
        val place = status.place(vehicle.name)
        if (vehicle.allows(SharePermission.LOCATION, now)) card("location") {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                    AppIcon(AppIcons.LOCATION, size = AppDimens.iconL, tint = AppColors.brand, filled = true)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BodyText(place?.address?.ifEmpty { null } ?: i18n("car_no_location"), maxLines = 2)
                        // 误差大的说清楚，不然用户会按着错的位置找
                        val rough = place != null && place.location.accuracy > ROUGH_METERS
                        val label = if (rough) i18n("car_parked_nearby", Formats.distance(place.location.accuracy)) else i18n("car_parked_location")
                        HintText(if (status.freshness(StatusPart.LOCATION, now) == Freshness.STALE) withTime(label, status, StatusPart.LOCATION) else label)
                    }
                    if (place != null) AppButton(i18n("common_navigate"), variant = ButtonVariant.Secondary, size = ButtonSize.Small, icon = AppIcons.NAVIGATE, pill = true) {
                        navigateTo(place)
                    }
                }
            }
        }
        card("tires") { Reveal(index = 3, group = entry) { TireInfo(status, now) } }
        card("stats") {
            AppCard {
                StatisticRow(2) { i ->
                    if (i == 0) Statistic(i18n("car_total_distance"), status.odometerKm.takeIf { status.reportedAt(StatusPart.MILEAGE) != null }, unit = "km", align = Alignment.CenterHorizontally)
                    else Statistic(i18n("car_cabin"), status.cabinCelsius.takeIf { status.freshness(StatusPart.CLIMATE, now) == Freshness.LIVE }, unit = "°C", align = Alignment.CenterHorizontally)
                }
            }
        }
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

/** 续航大数字 + 车锁 + 电量 + 电量条 */
@Composable
private fun EnergySummary(status: VehicleStatus, now: Long) {
    val hasEnergy = status.reportedAt(StatusPart.ENERGY) != null
    val liveEnergy = status.freshness(StatusPart.ENERGY, now) == Freshness.LIVE
    val charging = status.charging && liveEnergy
    val low = status.batteryPercent <= 20
    val energy = when {
        !hasEnergy -> AppColors.textSecondary
        charging -> AppColors.success
        low -> AppColors.danger
        else -> AppColors.brand
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Statistic(i18n("car_range"), status.rangeKm.takeIf { hasEnergy }, Modifier.weight(1f), unit = "km", size = AppFonts.display * 1.6f)
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            LockTag(status, now)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                AppIcon(if (charging) AppIcons.BATTERY_CHARGING else AppIcons.BATTERY, size = AppDimens.iconS, tint = energy)
                Text(if (hasEnergy) "${status.batteryPercent}%" else "--", style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary, fontWeight = FontWeight.SemiBold))
            }
        }
    }
    ProgressBar(if (hasEnergy) status.batteryPercent / 100f else 0f, Modifier.fillMaxWidth(), color = energy, trackColor = AppColors.track)
}

/** 更新时间，点一下刷新 */
@Composable
private fun RefreshHint(graph: AppGraph, status: VehicleStatus, now: Long, modifier: Modifier, onRefresh: () -> Unit) {
    val charging = status.charging && status.freshness(StatusPart.ENERGY, now) == Freshness.LIVE
    Row(
        modifier.touchTarget { throttleClick(onClick = onRefresh) }.padding(AppDimens.space1),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space1),
    ) {
        AppIcon(AppIcons.REFRESH, size = 14.dp, tint = AppColors.textSecondary)
        // 有一块是旧的，就不能写「更新于刚刚」
        val allLive = MAIN_PARTS.all { status.freshness(it, now) == Freshness.LIVE }
        val updated = if (allLive) i18n("car_updated_at", DateTimes.relative(DateTimes.fromMillis(status.updatedAtMillis), graph.clock.now())) else i18n("car_not_live")
        HintText(if (charging) i18n("car_charging_status", status.chargeMinutesLeft, updated) else updated)
    }
}

/** 续航 + 车辆图 */
@Composable
private fun FlatHero(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, now: Long, onRefresh: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        EnergySummary(status, now)
        VehicleArt(vehicle, status, now, Modifier.padding(horizontal = AppDimens.space2, vertical = AppDimens.space4))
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

private const val ROUGH_METERS = 100.0

/** 首屏上看得到的几块 */
private val MAIN_PARTS = listOf(StatusPart.ENERGY, StatusPart.DOORS)

/** 只有实时的「已上锁」才是绿色 */
@Composable
private fun LockTag(status: VehicleStatus, now: Long) {
    val text = if (status.locked) i18n("car_locked") else i18n("car_not_locked")
    val icon = if (status.locked) AppIcons.LOCK else AppIcons.UNLOCK
    when (status.freshness(StatusPart.DOORS, now)) {
        Freshness.LIVE -> Tag(text, color = if (status.locked) AppColors.success else AppColors.warning, size = TagSize.MEDIUM, icon = icon, pill = true)
        Freshness.STALE -> Tag(withTime(text, status, StatusPart.DOORS), color = AppColors.textSecondary, size = TagSize.MEDIUM, icon = icon, pill = true)
        Freshness.UNKNOWN -> Tag(i18n("car_doors_unknown"), color = AppColors.textSecondary, size = TagSize.MEDIUM, pill = true)
    }
}

/** 胎压：俯视车身 + 四个轮位的数值，异常标红 */
@Composable
internal fun TireInfo(status: VehicleStatus, now: Long) {
    val freshness = status.freshness(StatusPart.TIRES, now)
    if (status.tires.isEmpty() || freshness == Freshness.UNKNOWN) return
    val bad = status.tires.count { !it.normal }
    val summary = if (bad == 0) i18n("car_tires_normal") else i18n("car_bad_tires", bad)
    AppCard(i18n("car_tire_pressure"), subtitle = if (freshness == Freshness.LIVE) summary else withTime(summary, status, StatusPart.TIRES)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TireColumn(status.tires.getOrNull(0), status.tires.getOrNull(2), Modifier.weight(1f), Alignment.End)
            CarTopArt(Modifier.width(92.dp).padding(horizontal = AppDimens.space1), alerts = status.tires.map { !it.normal })
            TireColumn(status.tires.getOrNull(1), status.tires.getOrNull(3), Modifier.weight(1f), Alignment.Start)
        }
    }
}

@Composable
private fun TireColumn(front: TirePressure?, rear: TirePressure?, modifier: Modifier, align: Alignment.Horizontal) {
    Column(modifier.padding(horizontal = AppDimens.space3), horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(44.dp)) {
        listOf(front, rear).forEach { tire ->
            if (tire != null) Statistic(
                tire.position, tire.kpa.toDouble(), unit = "kPa", size = AppFonts.title * 1.1f, align = align,
                color = if (tire.normal) AppColors.textPrimary else AppColors.danger,
            )
        }
    }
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
        AppCard {
            Skeleton(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth()) {
                    repeat(4) { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { SkeletonAvatar(56.dp) } }
                }
            }
        }
    }
}
