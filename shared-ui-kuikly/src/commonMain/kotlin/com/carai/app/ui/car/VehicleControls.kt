package com.carai.app.ui.car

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
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.uikit.components.ActionButton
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
 * @param confirmOn 执行 [on] 前二次确认（解锁、开窗、开后备箱等影响安全的操作），确认后再验证指纹或面容
 */
internal class ControlSpec(
    val icon: IconData,
    val label: (VehicleStatus) -> String,
    val on: ControlCommand,
    val off: ControlCommand = on,
    val isOn: (VehicleStatus) -> Boolean = { false },
    val confirmOn: Boolean = false,
)

private val lock = ControlSpec(AppIcons.LOCK, { if (it.locked) "已上锁" else "已解锁" }, ControlCommand.UNLOCK, ControlCommand.LOCK, { !it.locked }, confirmOn = true)
private val ac = ControlSpec(AppIcons.AC, { if (it.acOn) "空调 ${Formats.temperature(it.acTargetCelsius)}" else "空调" }, ControlCommand.AC_ON, ControlCommand.AC_OFF, { it.acOn })
private val window = ControlSpec(AppIcons.WINDOW, { if (it.windowsOpen) "车窗已开" else "车窗" }, ControlCommand.WINDOW_OPEN, ControlCommand.WINDOW_CLOSE, { it.windowsOpen }, confirmOn = true)
private val trunk = ControlSpec(AppIcons.TRUNK, { if (it.trunkOpen) "后备箱已开" else "后备箱" }, ControlCommand.TRUNK_OPEN, ControlCommand.TRUNK_CLOSE, { it.trunkOpen }, confirmOn = true)
private val find = ControlSpec(AppIcons.HORN, { "寻车" }, ControlCommand.FIND)

/** 爱车首页的快捷按钮 / 控车页的全部按钮 */
internal val quickControls = listOf(lock, ac, window, trunk)
internal val allControls = listOf(lock, ac, window, trunk, find)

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
                        ) { control(if (on) spec.off else spec.on, null, spec.confirmOn && !on) }
                    }
                }
            }
        }
    }
}

/** 控车统一入口：前置条件 → 二次确认 + 身份验证 → 下发并等待结果 → 提示 */
@Composable
internal fun rememberVehicleControl(graph: AppGraph): (command: ControlCommand, temperature: Double?, confirm: Boolean) -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    return remember(graph, overlay, scope) {
        { command, temperature, confirm ->
            if (Router.ensure(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)) {
                scope.launch {
                    if (confirm && !overlay.confirm("确认${command.label}？", "请确认车辆周围环境安全")) return@launch
                    if (confirm) {
                        val auth = graph.core.biometric.authenticateIfEnrolled("验证身份以${command.label}")
                        if (auth is AppResult.Failure) {
                            if (auth.error !is AppError.Cancelled) overlay.toast(auth.error.userMessage)
                            return@launch
                        }
                    }
                    graph.core.tracker.click("vehicle_control", mapOf("command" to command.name.lowercase()))
                    graph.vehicles.control(command, temperature)
                        .onSuccess { overlay.toast("${command.label}成功") }
                        .onFailure { overlay.toast(it.userMessage) }
                }
            }
        }
    }
}
