package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.Freshness
import com.carai.app.domain.vehicle.StatusAlert
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.TirePressure
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.alerts
import com.carai.app.domain.vehicle.freshness
import com.carai.app.domain.vehicle.reportedAt
import com.carai.app.ui.common.HintText
import com.carai.app.uikit.components.AppBottomSheet
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.ProgressBar
import com.carai.app.uikit.components.SheetDrag
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.TagSize
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.util.touchTarget
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 续航大数字 + 车锁 + 电量 + 电量条 */
@Composable
internal fun EnergySummary(status: VehicleStatus, now: Long) {
    val hasEnergy = status.reportedAt(StatusPart.ENERGY) != null
    val liveEnergy = status.freshness(StatusPart.ENERGY, now) == Freshness.LIVE
    val charging = status.charging && liveEnergy
    val low = status.batteryPercent <= 20
    val energy = when {
        !hasEnergy -> AppColors.textSecondary
        low && !charging -> AppColors.danger
        else -> AppColors.success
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
internal fun RefreshHint(graph: AppGraph, status: VehicleStatus, now: Long, modifier: Modifier, onRefresh: () -> Unit) {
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

/**
 * 需要留意的情况，和 [LockTag] 一样的气泡，点了直接处理：胎压在面板里看，车窗、后备箱确认后关上。
 * 没上锁、电量低已经写在续航旁边，不重复提醒
 */
@Composable
internal fun AlertTags(graph: AppGraph, status: VehicleStatus, now: Long, modifier: Modifier = Modifier) {
    var tires by remember { mutableStateOf(false) }
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    val control = rememberVehicleControl(graph)
    val close: (ControlCommand) -> Unit = { command -> scope.launch { if (overlay.confirm(i18n("car_confirm_command", command.label))) control(command, null) } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AppDimens.space3), horizontalAlignment = Alignment.End) {
        status.alerts().forEach { alert ->
            when (alert) {
                StatusAlert.TIRES -> AlertTag(i18n("car_alert_tires"), alert, status, now, AppColors.danger) { tires = true }
                StatusAlert.WINDOWS -> AlertTag(i18n("car_windows_open"), alert, status, now, AppColors.warning) { close(ControlCommand.WINDOW_CLOSE) }
                StatusAlert.TRUNK -> AlertTag(i18n("car_trunk_open"), alert, status, now, AppColors.warning) { close(ControlCommand.TRUNK_CLOSE) }
                StatusAlert.BATTERY, StatusAlert.DOORS -> Unit
            }
        }
    }
    AppBottomSheet(tires, onDismiss = { tires = false }, title = i18n("car_tire_pressure"), drag = SheetDrag.ALL) {
        Column(Modifier.fillMaxWidth().padding(horizontal = AppDimens.pagePadding).padding(bottom = AppDimens.space5), Arrangement.spacedBy(AppDimens.space4), Alignment.CenterHorizontally) {
            HintText(i18n("car_bad_tires", status.tires.count { !it.normal }))
            TireBoard(status.tires)
        }
    }
}

@Composable
private fun AlertTag(text: String, alert: StatusAlert, status: VehicleStatus, now: Long, color: Color, onClick: () -> Unit) {
    val live = status.freshness(alert.part, now) == Freshness.LIVE
    Tag(
        if (live) text else withTime(text, status, alert.part), color = if (live) color else AppColors.textSecondary,
        size = TagSize.MEDIUM, icon = AppIcons.WARNING, pill = true, onClick = onClick,
    )
}

/** 胎压：俯视车身 + 四个轮位的数值，异常标红 */
@Composable
internal fun TireInfo(status: VehicleStatus, now: Long) {
    val freshness = status.freshness(StatusPart.TIRES, now)
    if (status.tires.isEmpty() || freshness == Freshness.UNKNOWN) return
    val bad = status.tires.count { !it.normal }
    val summary = if (bad == 0) i18n("car_tires_normal") else i18n("car_bad_tires", bad)
    AppCard(i18n("car_tire_pressure"), subtitle = if (freshness == Freshness.LIVE) summary else withTime(summary, status, StatusPart.TIRES)) { TireBoard(status.tires) }
}

@Composable
internal fun TireBoard(tires: List<TirePressure>) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TireColumn(tires.getOrNull(0), tires.getOrNull(2), Modifier.weight(1f), Alignment.End)
        CarTopArt(Modifier.width(92.dp).padding(horizontal = AppDimens.space1), alerts = tires.map { !it.normal })
        TireColumn(tires.getOrNull(1), tires.getOrNull(3), Modifier.weight(1f), Alignment.Start)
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

/** 首屏上看得到的几块 */
private val MAIN_PARTS = listOf(StatusPart.ENERGY, StatusPart.DOORS)
