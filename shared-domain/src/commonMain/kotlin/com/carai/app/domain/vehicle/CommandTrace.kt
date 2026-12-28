package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError

/** 一次控车有没有做成。和「为什么没做成」是两回事，原因见 [CommandCause] */
enum class CommandResult {
    SUCCEEDED, FAILED,
    /** 服务端没有收到，车没有执行 */
    NOT_RECEIVED,
    /** 等不到结果，**可能已经执行了** */
    UNCONFIRMED,
    RUNNING;

    val isFinal: Boolean get() = this != UNCONFIRMED && this != RUNNING
}

/** 能核实的失败原因。服务端返回的文字不算：它不是固定的取值，不能拿来下结论 */
enum class CommandCause(internal val textId: String) {
    /** 没有一个通道连得上，指令没有发出去 */
    NO_CONNECTION(textId = "control_cause_no_connection"),
    /** 服务端用错误码说明没有控车权限 */
    NO_PERMISSION(textId = "control_cause_no_permission");

    val text: String get() = i18n(textId)
}

/** 这次登录里，从这部手机对当前车发出的一次控车。只读，来自 [CommandLedger]；同一件事点了几次只有一条 */
class CommandTrace internal constructor(
    internal val operationId: String, val command: ControlCommand, val at: Long, val result: CommandResult, val cause: CommandCause?,
    /** 服务端返回的文字，不可信，只能原样显示 */
    val detail: String,
)

internal fun CommandOperation.trace(running: Boolean): CommandTrace {
    val error = (outcome as? CommandOutcome.Failed)?.error
    val result = when (outcome) {
        CommandOutcome.Done -> CommandResult.SUCCEEDED
        is CommandOutcome.Failed -> CommandResult.FAILED
        CommandOutcome.NotReceived -> CommandResult.NOT_RECEIVED
        null -> if (running) CommandResult.RUNNING else CommandResult.UNCONFIRMED
    }
    val cause = when {
        error == null -> null
        error.isNotSent -> CommandCause.NO_CONNECTION
        error is AppError.Business && error.code == ACCESS_DENIED -> CommandCause.NO_PERMISSION
        else -> null
    }
    return CommandTrace(id, request.command, startedAt, result, cause, if (cause == null) error?.userMessage.orEmpty() else "")
}
