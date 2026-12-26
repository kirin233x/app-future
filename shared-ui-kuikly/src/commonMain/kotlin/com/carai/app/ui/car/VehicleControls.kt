package com.carai.app.ui.car

import com.carai.app.core.i18n.tr
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.util.Formats
import com.carai.app.domain.AppGraph
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.FeatureGroup
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.isOn
import com.carai.app.domain.vehicle.supports
import com.carai.app.uikit.components.ActionButton
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.router.Router
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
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
)

private val lock = ControlSpec(AppIcons.LOCK, { if (it.locked) tr("已上锁", "Locked") else tr("已解锁", "Unlocked") }, ControlCommand.UNLOCK, ControlCommand.LOCK, { !it.locked })
private val ac = ControlSpec(AppIcons.AC, { if (it.acOn) tr("空调 ${Formats.temperature(it.acTargetCelsius)}", "Climate ${Formats.temperature(it.acTargetCelsius)}") else tr("空调", "Climate") }, ControlCommand.AC_ON, ControlCommand.AC_OFF, { it.acOn })
private val window = ControlSpec(AppIcons.WINDOW, { if (it.windowsOpen) tr("车窗已开", "Windows open") else tr("车窗", "Windows") }, ControlCommand.WINDOW_OPEN, ControlCommand.WINDOW_CLOSE, { it.windowsOpen })
private val trunk = ControlSpec(AppIcons.TRUNK, { if (it.trunkOpen) tr("后备箱已开", "Trunk open") else tr("后备箱", "Trunk") }, ControlCommand.TRUNK_OPEN, ControlCommand.TRUNK_CLOSE, { it.trunkOpen })
private val find = ControlSpec(AppIcons.HORN, { tr("寻车", "Find") }, ControlCommand.FIND)

/** 爱车首页的快捷按钮 / 控车页的全部按钮 */
internal val quickControls = listOf(lock, ac, window, trunk)
internal val allControls = listOf(lock, ac, window, trunk, find)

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
    VehicleFeature.entries.filter { it.group == FeatureGroup.COMFORT && vehicle.supports(it) }.map { f -> ControlSpec(f.icon, { f.label }, f.on, f.off, { it.isOn(f) }) }

/** 这款车支持的模式，每个一行开关 */
@Composable
internal fun VehicleModes(graph: AppGraph, vehicle: Vehicle, status: VehicleStatus) {
    val modes = VehicleFeature.entries.filter { it.group == FeatureGroup.MODE && vehicle.supports(it) }
    if (modes.isEmpty()) return
    val running by graph.vehicles.running.collectAsState()
    val control = rememberVehicleControl(graph)
    CellGroup(tr("车辆模式", "Vehicle modes")) {
        modes.forEach { f ->
            SwitchItem(f.label, status.isOn(f), { on -> control(if (on) f.on else f.off, null) }, description = f.description, loading = f.on in running || f.off in running)
        }
    }
}

@Composable
internal fun VehicleControls(graph: AppGraph, status: VehicleStatus, specs: List<ControlSpec>) {
    val running by graph.vehicles.running.collectAsState()
    val control = rememberVehicleControl(graph)
    // 正好 5 个时排一行，不让第二行只剩一个
    val columns = if (specs.size == 5) 5 else 4
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        specs.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until columns) {
                    val spec = row.getOrNull(i)
                    if (spec == null) Box(Modifier.weight(1f)) else {
                        val on = spec.isOn(status)
                        ActionButton(
                            spec.icon, spec.label(status), Modifier.weight(1f), active = on,
                            loading = spec.on in running || spec.off in running,
                        ) { control(if (on) spec.off else spec.on, null) }
                    }
                }
            }
        }
    }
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
                    val warning = command.warning
                    if (warning != null) {
                        if (!overlay.confirm(tr("确认${command.label}？", "${command.label}?"), warning)) return@launch
                        val auth = graph.core.biometric.authenticateIfEnrolled(tr("验证身份以${command.label}", "Verify your identity: ${command.label}"))
                        if (auth is AppResult.Failure) {
                            if (auth.error !is AppError.Cancelled) overlay.toast(auth.error.userMessage)
                            return@launch
                        }
                    }
                    graph.core.tracker.click("vehicle_control", mapOf("command" to command.name.lowercase()))
                    graph.vehicles.control(command, temperature)
                        .onSuccess { overlay.toast(tr("${command.label}成功", "${command.label}: done")) }
                        .onFailure { overlay.toast(it.userMessage) }
                }
            }
        }
    }
}
