package com.carai.app.domain.genui.action

import com.carai.app.domain.genui.tools.ControlCommand
import com.carai.app.domain.genui.tools.MockVehicleBackend
import com.carai.app.domain.genui.tools.Risk

enum class ControlPhase(val label: String, val terminal: Boolean = false) {
    IDLE("待执行"),
    AWAIT_CONFIRM("等待确认"),
    SENDING("指令发送中"),
    WAKING("正在唤醒车辆"),
    EXECUTING("车辆执行中"),
    SUCCESS("执行成功", true),
    FAILED("执行失败", true),
    CANCELLED("已取消", true),
}

data class ControlState(val command: ControlCommand, val phase: ControlPhase, val message: String = phase.label)

/**
 * VehicleControlPanel 内部的异步状态机：
 * （高风险先确认）→ 发送中 → 唤醒车辆（车辆休眠时）→ 执行中 → 成功/失败。
 *
 * 时间调度通过 [schedule] 注入：Kuikly 侧用 setTimeout，单测里用同步调度。
 */
class ControlStateMachine(
    val command: ControlCommand,
    private val backend: MockVehicleBackend,
    private val schedule: (delayMs: Int, block: () -> Unit) -> Unit,
    private val onChange: (ControlState) -> Unit,
    private val timing: Timing = Timing(),
) {
    data class Timing(val sendMs: Int = 700, val wakeMs: Int = 1500, val execMs: Int = 1200)

    var state: ControlState = ControlState(command, ControlPhase.IDLE)
        private set

    private fun move(phase: ControlPhase, message: String = phase.label) {
        state = ControlState(command, phase, message)
        onChange(state)
    }

    /** 开始执行：高风险指令停在 AWAIT_CONFIRM，等待 [confirm] */
    fun start() {
        if (state.phase != ControlPhase.IDLE && !state.phase.terminal) return
        if (command.risk == Risk.HIGH) move(ControlPhase.AWAIT_CONFIRM, "「${command.label}」为高风险操作，请确认")
        else run()
    }

    fun confirm() {
        if (state.phase == ControlPhase.AWAIT_CONFIRM) run()
    }

    fun cancel() {
        if (state.phase == ControlPhase.AWAIT_CONFIRM) move(ControlPhase.CANCELLED)
    }

    private fun run() {
        move(ControlPhase.SENDING)
        schedule(timing.sendMs) {
            if (backend.asleep) {
                move(ControlPhase.WAKING)
                schedule(timing.wakeMs) { execute() }
            } else execute()
        }
    }

    private fun execute() {
        move(ControlPhase.EXECUTING)
        schedule(timing.execMs) {
            val outcome = backend.executeControl(command.id)
            move(if (outcome.success) ControlPhase.SUCCESS else ControlPhase.FAILED, outcome.message)
        }
    }
}
