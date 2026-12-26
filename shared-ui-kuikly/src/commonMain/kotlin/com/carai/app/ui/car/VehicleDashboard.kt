package com.carai.app.ui.car

import com.carai.app.core.i18n.tr
import com.carai.app.uikit.motion.Reveal
import com.carai.app.uikit.motion.rememberRevealGroup
import androidx.compose.runtime.LaunchedEffect
import com.carai.app.uikit.window.readablePadding
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.uikit.components.SplitLayout
import com.carai.app.core.window.WindowInfo
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.LoadState
import com.carai.app.core.result.AppError
import androidx.compose.runtime.Composable
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.TirePressure
import com.carai.app.domain.vehicle.allows
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.supports
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.rememberMapLauncher
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.ProgressBar
import com.carai.app.uikit.components.Skeleton
import com.carai.app.uikit.components.SkeletonAvatar
import com.carai.app.uikit.components.SkeletonBlock
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.StatisticRow
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.TagSize
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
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
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp

/** 爱车面板：续航与车辆 → 快捷控车 → 位置 → 胎压 → 行驶数据 */
@Composable
internal fun VehicleDashboard(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus?, error: AppError?, bottom: Float, onRefresh: () -> Unit) {
    if (status == null) {
        StateView(error?.let { LoadState.Error(it) } ?: LoadState.Loading, onRetry = onRefresh, loading = { DashboardSkeleton() }) {}
        return
    }
    val navigateTo = rememberMapLauncher(graph, sendToCar = false)
    val list = rememberLazyListState()
    val entry = rememberRevealGroup()
    TabBarScrollEffect(list)
    // 宽屏：车辆与续航固定在左，操作和数据在右侧滚动
    val split = LocalWindowInfo.current.canSplit
    // 折叠后 hero 插到列表最前面，列表会停在原来那项上，看起来像少了一块
    LaunchedEffect(split) { if (!split && list.firstVisibleItemIndex <= 1) list.scrollToItem(0) }
    SplitLayout(!split, Modifier.fillMaxSize(), ratio = 0.5f, twoPaneMinWidth = WindowInfo.SPLIT_MIN_WIDTH.dp, list = {
        if (split) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 24.dp, end = 12.dp, bottom = bottom.dp)) { item { Hero(graph, vehicle, status, onRefresh) } }
    }, detail = { LazyColumn(
        Modifier.fillMaxSize(), state = list,
        contentPadding = if (split) PaddingValues(start = 12.dp, end = 24.dp, top = AppDimens.space2, bottom = bottom.dp) else readablePadding(bottom = bottom.dp),
        verticalArrangement = Arrangement.spacedBy(AppDimens.gap),
    ) {
        if (!split) item(key = "hero") { Hero(graph, vehicle, status, onRefresh) }
        item(key = "controls") {
            Reveal(index = 1, group = entry) { AppCard(tr("快捷控车", "Quick controls"), action = tr("全部", "All"), onAction = { Router.push(Pages.VEHICLE_CONTROL) }) { VehicleControls(graph, status, quickControls) } }
        }
        item(key = "entries") {
            AppCard(tr("用车", "Your car"), subtitle = if (vehicle.borrowed) tr("${vehicle.ownerName}授权给你 · ${untilText(vehicle.accessUntilMillis)}", "Shared by ${vehicle.ownerName} · ${untilText(vehicle.accessUntilMillis)}") else null) {
                EntryGrid(vehicleEntries(vehicle)) { Router.push(it.key) }
            }
        }
        if (vehicle.allows(SharePermission.LOCATION)) item(key = "location") {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                    AppIcon(AppIcons.LOCATION, size = AppDimens.iconL, tint = AppColors.brand, filled = true)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BodyText(status.address.ifEmpty { tr("暂时没有位置信息", "Location is not available") }, maxLines = 2)
                        HintText(tr("车辆停放位置", "Parked location"))
                    }
                    AppButton(tr("导航", "Navigate"), variant = ButtonVariant.Secondary, size = ButtonSize.Small, icon = AppIcons.NAVIGATE, pill = true) {
                        navigateTo(status.latitude, status.longitude, vehicle.name)
                    }
                }
            }
        }
        item(key = "tires") { Reveal(index = 3, group = entry) { TireInfo(status) } }
        item(key = "stats") {
            AppCard {
                StatisticRow(2) { i ->
                    if (i == 0) Statistic(tr("总里程", "Total distance"), status.odometerKm, unit = "km", align = Alignment.CenterHorizontally)
                    else Statistic(tr("车内温度", "Cabin"), status.cabinCelsius, unit = "°C", align = Alignment.CenterHorizontally)
                }
            }
        }
    } })
}

/** 当前车能用的功能，key 是页面名。被授权的车只显示车主允许的 */
private fun vehicleEntries(vehicle: Vehicle): List<EntryItem> = listOfNotNull(
    EntryItem(Pages.SCENES, tr("用车场景", "Scenes"), AppIcons.LAYERS).takeIf { vehicle.allows(SharePermission.CONTROL) },
    EntryItem(Pages.CHARGE_SETTINGS, tr("充电设置", "Charging"), AppIcons.BATTERY_CHARGING).takeIf { vehicle.allows(SharePermission.CHARGE) },
    EntryItem(Pages.CHARGING_HISTORY, tr("充电统计", "Energy"), AppIcons.CHARGE).takeIf { vehicle.allows(SharePermission.RECORDS) },
    EntryItem(Pages.TRIPS, tr("行程记录", "Trips"), AppIcons.ROUTE).takeIf { vehicle.allows(SharePermission.RECORDS) },
    EntryItem(Pages.DRIVING_REPORT, tr("行车报告", "Report"), AppIcons.CHART).takeIf { vehicle.allows(SharePermission.RECORDS) },
    EntryItem(Pages.SENTRY_EVENTS, tr("哨兵记录", "Sentry"), AppIcons.SHIELD).takeIf { vehicle.allows(SharePermission.RECORDS) && vehicle.supports(VehicleFeature.SENTRY) },
    EntryItem(Pages.VEHICLE_SHARES, tr("用车授权", "Sharing"), AppIcons.KEY).takeUnless { vehicle.borrowed },
    EntryItem(Pages.SOFTWARE_UPDATE, tr("系统升级", "Updates"), AppIcons.DOWNLOAD).takeUnless { vehicle.borrowed },
)

/** 续航大数字 + 电量条 + 车辆图 */
@Composable
private fun Hero(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, onRefresh: () -> Unit) {
    val low = status.batteryPercent <= 20
    val energy = when {
        status.charging -> AppColors.success
        low -> AppColors.danger
        else -> AppColors.brand
    }
    Column(Modifier.fillMaxWidth().padding(top = AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Statistic(tr("预计续航", "Range"), status.rangeKm, Modifier.weight(1f), unit = "km", size = AppFonts.display * 1.6f)
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                Tag(if (status.locked) tr("已上锁", "Locked") else tr("未上锁", "Unlocked"), color = if (status.locked) AppColors.success else AppColors.warning, size = TagSize.MEDIUM, icon = if (status.locked) AppIcons.LOCK else AppIcons.UNLOCK, pill = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    AppIcon(if (status.charging) AppIcons.BATTERY_CHARGING else AppIcons.BATTERY, size = AppDimens.iconS, tint = energy)
                    Text("${status.batteryPercent}%", style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary, fontWeight = FontWeight.SemiBold))
                }
            }
        }
        ProgressBar(status.batteryPercent / 100f, Modifier.fillMaxWidth(), color = energy, trackColor = AppColors.track)
        if (vehicle.imageUrl.isEmpty()) {
            CarSideArt(Modifier.fillMaxWidth().padding(horizontal = AppDimens.space2, vertical = AppDimens.space4), lightsOn = !status.locked)
        } else {
            AppImage(vehicle.imageUrl, Modifier.fillMaxWidth().aspectRatio(16f / 9f), shape = RoundedCornerShape(AppDimens.radiusCard))
        }
        Row(
            Modifier.align(Alignment.CenterHorizontally).throttleClick(onClick = onRefresh).padding(AppDimens.space1),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space1),
        ) {
            AppIcon(AppIcons.REFRESH, size = 14.dp, tint = AppColors.textSecondary)
            val updated = tr("更新于 ${DateTimes.relative(DateTimes.fromMillis(status.updatedAtMillis), graph.clock.now())}", "Updated ${DateTimes.relative(DateTimes.fromMillis(status.updatedAtMillis), graph.clock.now())}")
            HintText(if (status.charging) tr("充电中 · 约 ${status.chargeMinutesLeft} 分钟充满 · $updated", "Charging · about ${status.chargeMinutesLeft} min to full · $updated") else updated)
        }
    }
}

/** 胎压：俯视车身 + 四个轮位的数值，异常标红 */
@Composable
internal fun TireInfo(status: VehicleStatus) {
    if (status.tires.isEmpty()) return
    val bad = status.tires.count { !it.normal }
    AppCard(tr("胎压", "Tire pressure"), subtitle = if (bad == 0) tr("四轮正常", "All tires normal") else tr("$bad 个轮胎异常，请尽快检查", "Tires needing attention: $bad. Please check soon.")) {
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
