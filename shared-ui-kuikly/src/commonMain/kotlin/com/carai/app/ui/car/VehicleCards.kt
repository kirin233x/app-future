package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.Freshness
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleAbility
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.allows
import com.carai.app.domain.vehicle.freshness
import com.carai.app.domain.vehicle.place
import com.carai.app.domain.vehicle.reportedAt
import com.carai.app.domain.vehicle.supports
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.rememberMapLauncher
import com.carai.app.uikit.components.AppBottomSheet
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.GaugeProgress
import com.carai.app.uikit.components.SheetDrag
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.IntrinsicSize
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.carai.app.uikit.components.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

/** 空调和位置，两张小卡片并排；只有一张时占满整行。不支持空调、没授权看位置的不显示 */
@Composable
internal fun VehicleCards(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, now: Long) {
    val climate = vehicle.supports(VehicleAbility.CLIMATE)
    val location = vehicle.allows(SharePermission.LOCATION, now)
    if (!climate && !location) return
    // 两张一样高，跟内容多的那张
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
        if (climate) ClimateSmallCard(graph, status, now, Modifier.weight(1f).fillMaxHeight())
        if (location) LocationSmallCard(graph, vehicle, status, now, Modifier.weight(1f).fillMaxHeight())
    }
}

/** 点右上角开关空调，点卡片调温度 */
@Composable
private fun ClimateSmallCard(graph: AppGraph, status: VehicleStatus, now: Long, modifier: Modifier) {
    var adjusting by remember { mutableStateOf(false) }
    val running = runningCommands(graph, status.vin)
    val toggle = rememberClimateToggle(graph, status, now)
    val live = status.freshness(StatusPart.CLIMATE, now) == Freshness.LIVE
    val on = live && status.acOn
    SmallCard(
        AppIcons.AC, i18n("car_climate"), modifier, onClick = { adjusting = true },
        button = {
            AppIconButton(
                AppIcons.POWER, (if (on) ControlCommand.AC_OFF else ControlCommand.AC_ON).label, size = ButtonSize.Medium,
                variant = if (on) ButtonVariant.Primary else ButtonVariant.Secondary,
                loading = ControlCommand.AC_ON in running || ControlCommand.AC_OFF in running, onClick = toggle,
            )
        },
    ) {
        Text(if (live) Formats.temperature(status.acTargetCelsius) else "--", style = TextStyle(fontSize = AppFonts.display, color = AppColors.textPrimary, fontWeight = FontWeight.SemiBold))
        val state = if (!live) i18n("car_unknown") else if (on) i18n("car_on") else i18n("car_off")
        HintText(listOfNotNull(cabinText(status, now), state).joinToString(" · "), maxLines = 2)
    }
    AppBottomSheet(adjusting, onDismiss = { adjusting = false }, title = i18n("car_climate"), drag = SheetDrag.ALL) {
        Column(Modifier.fillMaxWidth().padding(horizontal = AppDimens.pagePadding).padding(bottom = AppDimens.space5), Arrangement.spacedBy(AppDimens.space3), Alignment.CenterHorizontally) {
            cabinText(status, now)?.let { HintText(it) }
            ClimatePanel(graph, status, now)
        }
    }
}

/** 停在哪里，点一下导航过去 */
@Composable
private fun LocationSmallCard(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, now: Long, modifier: Modifier) {
    val navigateTo = rememberMapLauncher(graph, sendToCar = false)
    val place = status.place(vehicle.name)
    SmallCard(
        AppIcons.LOCATION, i18n("car_location"), modifier, onClick = place?.let { { navigateTo(it) } },
        button = { if (place != null) AppIconButton(AppIcons.NAVIGATE, i18n("common_navigate"), size = ButtonSize.Medium, variant = ButtonVariant.Secondary) { navigateTo(place) } },
    ) {
        Text(
            place?.address?.ifEmpty { null } ?: i18n("car_no_location"), maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.SemiBold),
        )
        // 误差大、不是最新的都说清楚，不然用户会按着错的位置找
        val rough = place?.location?.accuracy?.takeIf { it > ROUGH_METERS }?.let { i18n("car_location_error", Formats.distance(it)) }
        val at = status.reportedAt(StatusPart.LOCATION)?.takeIf { place != null }
            ?.let { i18n("car_updated_at", if (status.freshness(StatusPart.LOCATION, now) == Freshness.LIVE) DateTimes.relative(DateTimes.fromMillis(it), graph.clock.now()) else DateTimes.formatMillis(it, "MM-dd HH:mm")) }
        val hint = listOfNotNull(rough, at).joinToString(" · ")
        if (hint.isNotEmpty()) HintText(hint, maxLines = 2)
    }
}

/** 小卡片：左上角图标和名称，右上角一个按钮，下面是内容 */
@Composable
private fun SmallCard(icon: IconData, title: String, modifier: Modifier, onClick: (() -> Unit)?, button: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AppCard(modifier = modifier, onClick = onClick) {
        Row(Modifier.fillMaxWidth().heightIn(min = AppDimens.buttonHeightM), Arrangement.spacedBy(AppDimens.space2), Alignment.CenterVertically) {
            AppIcon(icon, size = AppDimens.iconM, tint = AppColors.brand)
            HintText(title, Modifier.weight(1f), maxLines = 1)
            button()
        }
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space1), content = content)
    }
}

/** 「车内 28°C」，不是最新的带上时间；没报过的为 null */
internal fun cabinText(status: VehicleStatus, now: Long): String? {
    if (status.reportedAt(StatusPart.CLIMATE) == null) return null
    val cabin = i18n("car_cabin_at", Formats.temperature(status.cabinCelsius))
    return if (status.freshness(StatusPart.CLIMATE, now) == Freshness.LIVE) cabin else withTime(cabin, status, StatusPart.CLIMATE)
}

/** 调空调：先调目标温度，再下发（避免每按一下就发一条指令） */
@Composable
internal fun ClimatePanel(graph: AppGraph, s: VehicleStatus, now: Long) {
    val running = runningCommands(graph, s.vin)
    val control = rememberVehicleControl(graph)
    var target by remember(s.acTargetCelsius) { mutableStateOf(s.acTargetCelsius) }
    val live = s.freshness(StatusPart.CLIMATE, now) == Freshness.LIVE
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            AppIconButton(AppIcons.MINUS, i18n("car_lower_temperature"), variant = ButtonVariant.Secondary, enabled = target > MIN_TEMP) { target = (target - TEMP_STEP).coerceAtLeast(MIN_TEMP) }
            GaugeProgress(target.toFloat(), min = MIN_TEMP.toFloat(), max = MAX_TEMP.toFloat(), size = 168.dp, ticks = 8) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Formats.temperature(target), style = TextStyle(fontSize = AppFonts.display, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
                    HintText(if (!live) i18n("car_unknown") else if (s.acOn) i18n("car_on") else i18n("car_off"))
                }
            }
            AppIconButton(AppIcons.ADD, i18n("car_raise_temperature"), variant = ButtonVariant.Secondary, enabled = target < MAX_TEMP) { target = (target + TEMP_STEP).coerceAtMost(MAX_TEMP) }
        }
        Row(Modifier.fillMaxWidth().padding(top = AppDimens.space3), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            // 不确定时两个都给，由用户选
            if (s.acOn || !live) AppButton(i18n("car_turn_off"), Modifier.weight(1f), variant = ButtonVariant.Secondary, loading = ControlCommand.AC_OFF in running) { control(ControlCommand.AC_OFF, null) }
            AppButton(
                if (s.acOn && live) i18n("car_apply_temperature") else i18n("car_turn_on_climate"), Modifier.weight(1f), icon = AppIcons.AC,
                enabled = !live || !s.acOn || target != s.acTargetCelsius, loading = ControlCommand.AC_ON in running,
            ) { control(ControlCommand.AC_ON, target) }
        }
    }
}

private const val ROUGH_METERS = 100.0
private const val MIN_TEMP = 16.0
private const val MAX_TEMP = 32.0
private const val TEMP_STEP = 0.5
