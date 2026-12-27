package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrElse
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.AppGraph
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.FeatureGroup
import com.carai.app.domain.vehicle.Freshness
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.Support
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.blocked
import com.carai.app.domain.vehicle.freshness
import com.carai.app.domain.vehicle.isCommandUnknown
import com.carai.app.domain.vehicle.isOn
import com.carai.app.domain.vehicle.of
import com.carai.app.domain.vehicle.reportedAt
import com.carai.app.domain.vehicle.support
import com.carai.app.domain.vehicle.supports
import com.carai.app.ui.common.approve
import com.carai.app.uikit.components.ActionButton
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 一个控车按钮的配置：开 / 关两条指令共用一个按钮。新增按钮只加配置，不改 UI。
 * 要不要二次确认由 [ControlCommand.warning] 决定，这里不用写
 */
internal class ControlSpec(
    val icon: IconData,
    val label: (VehicleStatus) -> String,
    val on: ControlCommand,
    val off: ControlCommand = on,
    val isOn: (VehicleStatus) -> Boolean = { false },
    /** 开关状态来自车况的哪一块；没有开关状态的不用写 */
    val part: StatusPart? = null,
    val name: () -> String = { "" },
)

private val lock = ControlSpec(AppIcons.LOCK, { if (it.locked) i18n("car_locked") else i18n("car_unlocked") }, ControlCommand.UNLOCK, ControlCommand.LOCK, { !it.locked }, StatusPart.DOORS, { i18n("car_door_lock") })
private val ac = ControlSpec(AppIcons.AC, { if (it.acOn) i18n("car_climate_at", Formats.temperature(it.acTargetCelsius)) else i18n("car_climate") }, ControlCommand.AC_ON, ControlCommand.AC_OFF, { it.acOn }, StatusPart.CLIMATE, { i18n("car_climate") })
private val window = ControlSpec(AppIcons.WINDOW, { if (it.windowsOpen) i18n("car_windows_open") else i18n("car_windows") }, ControlCommand.WINDOW_OPEN, ControlCommand.WINDOW_CLOSE, { it.windowsOpen }, StatusPart.DOORS, { i18n("car_windows") })
private val trunk = ControlSpec(AppIcons.TRUNK, { if (it.trunkOpen) i18n("car_trunk_open") else i18n("car_trunk") }, ControlCommand.TRUNK_OPEN, ControlCommand.TRUNK_CLOSE, { it.trunkOpen }, StatusPart.DOORS, { i18n("car_trunk") })
private val find = ControlSpec(AppIcons.HORN, { i18n("car_find") }, ControlCommand.FIND)

/** 这辆车能用的按钮：爱车首页的快捷按钮 / 控车页的全部按钮 */
internal fun quickControls(vehicle: Vehicle) = listOf(lock, ac, window, trunk).filter { vehicle.supports(it.on) }
internal fun allControls(vehicle: Vehicle) = quickControls(vehicle) + listOf(find).filter { vehicle.supports(it.on) }

internal val VehicleFeature.icon: IconData
    get() = when (this) {
        VehicleFeature.SEAT_HEAT -> AppIcons.SEAT
        VehicleFeature.WHEEL_HEAT -> AppIcons.STEERING
        VehicleFeature.DEFROST -> AppIcons.HEAT
        VehicleFeature.BATTERY_PREHEAT -> AppIcons.BATTERY_CHARGING
        VehicleFeature.SENTRY -> AppIcons.SHIELD
        VehicleFeature.PET_MODE -> AppIcons.PET
        VehicleFeature.CAMP_MODE -> AppIcons.CAMP
    }

/** 单独列出一条指令时用的图标 */
internal val ControlCommand.icon: IconData
    get() = VehicleFeature.of(this)?.icon ?: when (this) {
        ControlCommand.UNLOCK -> AppIcons.UNLOCK
        ControlCommand.LOCK -> AppIcons.LOCK
        ControlCommand.AC_ON, ControlCommand.AC_OFF -> AppIcons.AC
        ControlCommand.WINDOW_OPEN, ControlCommand.WINDOW_CLOSE -> AppIcons.WINDOW
        ControlCommand.TRUNK_OPEN, ControlCommand.TRUNK_CLOSE -> AppIcons.TRUNK
        else -> AppIcons.HORN
    }

/** 这款车支持的加热、除霜按钮 */
internal fun comfortControls(vehicle: Vehicle): List<ControlSpec> =
    VehicleFeature.entries.filter { it.group == FeatureGroup.COMFORT && vehicle.supports(it) }.map { f -> ControlSpec(f.icon, { f.label }, f.on, f.off, { it.isOn(f) }, StatusPart.FEATURES, { f.label }) }

/** 这款车支持的模式，每个一行开关；升级系统后才有的也列出来，不能点。现在不能开的写明原因 */
@Composable
internal fun VehicleModes(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus, now: Long) {
    val modes = VehicleFeature.entries.filter { it.group == FeatureGroup.MODE && vehicle.support(it) != Support.No }
    if (modes.isEmpty()) return
    val running = runningCommands(graph, vehicle.vin)
    val control = rememberVehicleControl(graph)
    val freshness = status.freshness(StatusPart.FEATURES, now)
    CellGroup(i18n("car_vehicle_modes")) {
        modes.forEach { f ->
            val on = freshness != Freshness.UNKNOWN && status.isOn(f)
            val blocked = vehicle.blocked(if (on) f.off else f.on, status, now)
            SwitchItem(
                if (freshness == Freshness.LIVE) f.label else withTime(f.label, status, StatusPart.FEATURES), on, { control(if (it) f.on else f.off, null) },
                description = blocked?.message ?: f.description,
                enabled = blocked == null, loading = f.on in running || f.off in running,
            )
        }
    }
}

@Composable
internal fun VehicleControls(graph: AppGraph, status: VehicleStatus, specs: List<ControlSpec>, now: Long) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    val running = runningCommands(graph, status.vin)
    val control = rememberVehicleControl(graph)
    // 正好 5 个时排一行，不让第二行只剩一个
    val columns = if (specs.size == 5) 5 else 4
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        specs.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until columns) {
                    val spec = row.getOrNull(i)
                    if (spec == null) Box(Modifier.weight(1f)) else {
                        val live = spec.part == null || status.freshness(spec.part, now) == Freshness.LIVE
                        val on = live && spec.isOn(status)
                        ActionButton(
                            spec.icon, if (live) spec.label(status) else spec.name(), Modifier.weight(1f), active = on,
                            loading = spec.on in running || spec.off in running,
                        ) {
                            if (live) control(if (on) spec.off else spec.on, null) else scope.launch {
                                // 不知道现在是开是关，不能替用户猜「反过来」是哪一个
                                val both = listOf(spec.off, spec.on)
                                overlay.actionSheet(both.map { SheetAction(it.label, icon = it.icon) }, i18n("car_pick_command", spec.name()))?.let { control(both[it], null) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 不是最新的内容带上时间：「已上锁（3 小时前）」；没报过的是「（未知）」 */
internal fun withTime(text: String, status: VehicleStatus, part: StatusPart): String {
    val at = status.reportedAt(part) ?: return i18n("car_as_of", text, i18n("car_unknown"))
    return i18n("car_as_of", text, DateTimes.formatMillis(at, "MM-dd HH:mm"))
}

/** 每分钟更新一次的当前时间：页面一直开着时，车况也会从「实时」变成「过期」 */
@Composable
internal fun rememberNow(graph: AppGraph): Long {
    var now by remember { mutableStateOf(graph.clock.nowMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MINUTE_MS)
            now = graph.clock.nowMillis()
        }
    }
    return now
}

private const val MINUTE_MS = 60_000L

/** 这辆车正在执行的指令，用来显示 loading */
@Composable
internal fun runningCommands(graph: AppGraph, vin: String): Set<ControlCommand> {
    val running by graph.vehicles.running.collectAsState()
    return running.of(vin)
}

/** 控车统一入口：前置条件 → 二次确认 + 身份验证 → 下发并等待结果 → 提示 */
@Composable
internal fun rememberVehicleControl(graph: AppGraph): (command: ControlCommand, temperature: Double?) -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    return remember(graph, overlay, scope) {
        { command, temperature ->
            if (Router.ensure(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)) {
                scope.launch {
                    val order = graph.vehicles.order(command, temperature).getOrElse { overlay.showError(it); return@launch }
                    val approval = command.warning?.let { warning ->
                        overlay.approve(graph, order, i18n("car_confirm_command", command.label), warning, i18n("car_verify_for_command", command.label)) ?: return@launch
                    }
                    graph.core.tracker.click("vehicle_control", mapOf("command" to command.name.lowercase()))
                    var result = graph.vehicles.control(order, approval)
                    // 不知道有没有执行：让用户选择再查一次，不提供「重试」
                    while (result.errorOrNull()?.isCommandUnknown == true) {
                        val check = overlay.confirm(i18n("car_result_unknown", command.label), result.errorOrNull()!!.userMessage, i18n("car_check_result"), i18n("common_got_it"))
                        if (!check) return@launch
                        result = overlay.withLoading { graph.vehicles.checkResult(order) }
                    }
                    result
                        .onSuccess { overlay.toast(i18n("car_command_done", command.label)) }
                        .onFailure { overlay.showError(it) }
                }
            }
        }
    }
}
