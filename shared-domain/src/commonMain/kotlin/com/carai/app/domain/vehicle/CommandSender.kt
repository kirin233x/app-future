package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.NetworkException
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.util.PollStep
import com.carai.app.core.util.poll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/** 正在执行、页面还在等结果的一条指令。结果未知、页面已经不等了的不在这里 */
class RunningCommand internal constructor(val operationId: String, val vin: String, val command: ControlCommand)

/** 这辆车正在执行的指令 */
fun List<RunningCommand>.of(vin: String): Set<ControlCommand> = filter { it.vin == vin }.map { it.command }.toSet()

/** 不知道指令有没有执行：等不到结果，或者发出去以后断网。**不能当成失败**，见 [VehicleManager.checkResult] */
val AppError.isCommandUnknown: Boolean get() = this is AppError.Platform && code == COMMAND_UNKNOWN

/** 控车、场景共用：不知道有没有执行 */
internal fun commandUnknown() = AppError.Platform(COMMAND_UNKNOWN, i18n("vehicle_command_unknown"))

/** 请求可能已经到了服务端：断网、超时、服务端出错、回复看不懂。明确拒绝的（参数错误、没有权限）不算 */
internal val AppError.maybeDelivered: Boolean
    get() = when (this) {
        is AppError.Network -> (cause as? NetworkException)?.retryable != false
        is AppError.Http -> status >= 500
        is AppError.Parse, is AppError.Unknown -> true
        else -> false
    }

private const val COMMAND_UNKNOWN = "command_unknown"
private const val NOT_FOUND = 40401

/**
 * 控车指令从发出到有结果：下发 → 受理 → 成功 / 失败 / 结果未知。每次操作一条记录（[CommandLedger]），结果只按这次操作的编号查。
 *
 * 控制同一个东西的上一次操作还没有结果时，先查清楚再决定（[earlier]）：
 * - 刚刚点过一模一样的：不再发，用上一次的结果；
 * - 同一条指令、参数不同，或者隔了一会儿：上一次有结果了才发，还不知道就拒绝，并说明这次没有发；
 * - 反过来的指令（开空调之后关）：不是重发，直接发。
 *
 * @param channels 按优先顺序排列，用第一个有授权并且连得上的
 */
internal class CommandSender(private val channels: List<CommandChannel>, private val ledger: CommandLedger, private val userId: () -> String?) {
    private val _running = MutableStateFlow<List<RunningCommand>>(emptyList())
    val running: StateFlow<List<RunningCommand>> = _running.asStateFlow()

    fun reset() {
        _running.value = emptyList()
        ledger.clear()
    }

    /**
     * [active] 变成 false（换了登录）后不再继续。
     * [finish] 拿到结果后刷新车况，做完才算执行结束：提前放开的话，按钮显示的还是旧状态，用户会再点一次
     */
    suspend fun <T> send(vehicle: Vehicle, order: ControlOrder, active: () -> Boolean, finish: suspend (AppResult<Unit>) -> AppResult<T>): AppResult<T> {
        val mine = occupy(order) ?: return invalid(i18n("vehicle_command_running"))
        try {
            return finish(sendOnce(vehicle, order, active))
        } finally {
            _running.update { list -> list.filterNot { it === mine } }
        }
    }

    private suspend fun sendOnce(vehicle: Vehicle, order: ControlOrder, active: () -> Boolean): AppResult<Unit> {
        // 同一次操作又提交了一遍
        ledger.find(order.operationId)?.let { return settle(it).toResult() }
        earlier(order)?.let { return it }
        if (!active()) return ended()
        val operation = ledger.open(order, userId())
        if (!active()) { ledger.drop(operation.id); return ended() }
        return execute(vehicle, operation, active)?.let { ledger.settle(operation.id, it) }.toResult()
    }

    /** 查这一次操作的结果，不会重新下发。没有它的记录时也是「不知道」 */
    suspend fun check(operationId: String): AppResult<Unit> = ledger.find(operationId)?.let { settle(it) }.toResult()

    val traceChanges: Flow<*> = ledger.changes
    fun traces(loginId: Long?, vin: String): List<CommandTrace> = ledger.of(loginId, vin).map { o -> o.trace(running = _running.value.any { it.operationId == o.id }) }

    /** 上一次操作对这一次的影响；null 表示可以下发 */
    private suspend fun earlier(order: ControlOrder): AppResult<Unit>? {
        for (last in ledger.unsettledBefore(order)) {
            val outcome = settle(last)
            val sameTap = last.request == ControlRequest(order.command, order.temperature) && !last.superseded && ledger.age(last) in 0 until SAME_TAP_MS
            if (sameTap && (outcome == null || outcome == CommandOutcome.Done)) {
                ledger.change(last.id) { it.copy(joined = it.joined + order.operationId) }
                return outcome.toResult()
            }
            if (outcome == null && last.request.command == order.command && ledger.age(last) in 0 until CommandLedger.KEEP_MS) return invalid(i18n("vehicle_command_previous_unknown"))
        }
        return null
    }

    /** 已经有结果的直接给，没有的查一次；null 表示还是不知道 */
    private suspend fun settle(operation: CommandOperation): CommandOutcome? {
        operation.outcome?.let { return it }
        val outcome = when (val r = query(operation)) {
            is AppResult.Success -> r.value.outcome()
            // 受理过的又查不到，只能说明记录没了；还在下发的也可能只是没送到
            is AppResult.Failure -> CommandOutcome.NotReceived.takeIf { r.error.isNotFound && operation.serverId == null && _running.value.none { it.operationId == operation.id } }
        }
        return outcome?.let { ledger.settle(operation.id, it) }
    }

    private suspend fun query(operation: CommandOperation): AppResult<CommandTicket> {
        if (operation.channel.isEmpty()) return AppResult.Failure(AppError.Business(NOT_FOUND, ""))
        val channel = channels.firstOrNull { it.id == operation.channel } ?: return AppResult.Failure(notSent(""))
        return channel.result(operation.vin, operation.serverId ?: operation.idempotencyKey)
    }

    /** 只有确定没送出去才换下一个通道；可能已经送到的不换，否则车会收到两次。返回 null 表示一个通道都没送出去 */
    private suspend fun deliver(vehicle: Vehicle, operation: CommandOperation, onUnsent: (AppError) -> Unit): Pair<CommandOperation, AppResult<CommandTicket>>? {
        for (channel in channels) {
            if (channel.requires?.let { !vehicle.supports(it) } == true || !channel.available(operation.vin)) continue
            ledger.change(operation.id) { it.copy(channel = channel.id) }
            val r = channel.send(operation.vin, operation.idempotencyKey, operation.request)
            if (r is AppResult.Failure && r.error.isNotSent) onUnsent(r.error) else return operation.copy(channel = channel.id) to r
        }
        return null
    }

    /** null 表示等不到结果 */
    private suspend fun execute(vehicle: Vehicle, opened: CommandOperation, active: () -> Boolean): CommandOutcome? {
        var unsent = notSent(i18n("vehicle_no_connection"))
        val (sent, reply) = deliver(vehicle, opened) { unsent = it } ?: return CommandOutcome.Failed(unsent)
        val doubt = (reply as? AppResult.Failure)?.error
        val operation = when (reply) {
            is AppResult.Failure -> if (reply.error.maybeDelivered) sent else return CommandOutcome.Failed(reply.error)
            is AppResult.Success -> {
                reply.value.outcome()?.let { return it }
                ledger.change(sent.id) { it.copy(serverId = reply.value.id) }
                sent.copy(serverId = reply.value.id)
            }
        }
        val result = poll<CommandOutcome?>(intervalMs = 1_000, timeoutMs = if (doubt == null) RESULT_TIMEOUT_MS else DOUBT_TIMEOUT_MS) {
            if (!active()) return@poll PollStep.Done(null)
            when (val r = query(operation)) {
                is AppResult.Success -> r.value.outcome()?.let { PollStep.Done(it) } ?: PollStep.Continue
                is AppResult.Failure -> when {
                    // 服务端没有这条指令：确实没送到，是真的失败
                    doubt != null && r.error.isNotFound -> PollStep.Done(CommandOutcome.Failed(doubt))
                    // 查询时断一下网不代表指令失败
                    r.error.maybeDelivered -> PollStep.Continue
                    else -> PollStep.Done(null)
                }
            }
        }
        return (result as? AppResult.Success)?.value
    }

    /** 同一辆车上控制同一个东西的指令正在执行时返回 null */
    private fun occupy(order: ControlOrder): RunningCommand? {
        val mine = RunningCommand(order.operationId, order.vin, order.command)
        fun busy(list: List<RunningCommand>) = list.of(order.vin).any { it in order.command.sameTarget }
        val before = _running.getAndUpdate { list -> if (busy(list)) list else list + mine }
        return mine.takeUnless { busy(before) }
    }

    private fun ended() = AppResult.Failure(AppError.Unauthorized())

    private fun invalid(message: String) = AppResult.Failure(AppError.Validation(message))

    private fun CommandOutcome?.toResult(): AppResult<Unit> = when (this) {
        null -> AppResult.Failure(commandUnknown())
        CommandOutcome.Done -> AppResult.Success(Unit)
        is CommandOutcome.Failed -> AppResult.Failure(error)
        CommandOutcome.NotReceived -> AppResult.Failure(AppError.Platform("command_not_received", i18n("vehicle_command_not_received")))
    }

    /** 还在执行时为 null */
    private fun CommandTicket.outcome(): CommandOutcome? = when (state) {
        CommandState.PENDING -> null
        CommandState.SUCCESS -> CommandOutcome.Done
        CommandState.FAILED -> CommandOutcome.Failed(AppError.Platform("command_failed", message.ifBlank { i18n("vehicle_command_failed") }))
    }

    private val AppError.isNotFound: Boolean get() = (this is AppError.Business && code == NOT_FOUND) || (this is AppError.Http && status == 404)

    private companion object {
        const val RESULT_TIMEOUT_MS = 30_000L
        /** 下发时就断网了，不让用户等满 30 秒 */
        const val DOUBT_TIMEOUT_MS = 8_000L
        /** 这段时间里又点了一模一样的，当成是同一件事；再久车的状态可能已经变了，要重新发 */
        const val SAME_TAP_MS = 2 * 60_000L
    }
}
