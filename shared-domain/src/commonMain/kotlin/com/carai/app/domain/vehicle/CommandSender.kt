package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.NetworkException
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.util.Ids
import com.carai.app.core.util.PollStep
import com.carai.app.core.util.poll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/**
 * 正在执行的一条指令。每次执行是一个新对象，结束时只移除自己，不影响后来的同一条指令。
 * [id] 由手机生成，作为幂等键发给服务端：回复丢了也能用它查结果，重复收到同一个 id 服务端只执行一次
 */
class RunningCommand internal constructor(val vin: String, val command: ControlCommand) {
    internal var id: String = Ids.uuid()
    /** 从哪个通道发的，就从哪个通道查 */
    internal var channel: CommandChannel? = null
}

/** 这辆车正在执行的指令 */
fun List<RunningCommand>.of(vin: String): Set<ControlCommand> = filter { it.vin == vin }.map { it.command }.toSet()

/** 不知道指令有没有执行：等不到结果，或者发出去以后断网。**不能当成失败**，见 [VehicleManager.checkResult] */
val AppError.isCommandUnknown: Boolean get() = this is AppError.Platform && code == COMMAND_UNKNOWN

private const val COMMAND_UNKNOWN = "command_unknown"
private const val NOT_FOUND = 40401

/**
 * 控车指令从发出到有结果：下发 → 受理 → 成功 / 失败 / 结果未知。
 *
 * 结果未知的会记住（页面关掉、中途取消也一样）。再次下发同一条指令时先查上一次的结果：
 * 已经成功就直接返回，确定没执行才重新发，还不知道就不发。
 *
 * @param channels 按优先顺序排列，用第一个有授权并且连得上的
 */
internal class CommandSender(private val channels: List<CommandChannel>) {
    private val _running = MutableStateFlow<List<RunningCommand>>(emptyList())
    val running: StateFlow<List<RunningCommand>> = _running.asStateFlow()

    /** 已经发出、还没有明确结果的 */
    private val unsettled = MutableStateFlow<List<RunningCommand>>(emptyList())

    fun reset() {
        _running.value = emptyList()
        unsettled.value = emptyList()
    }

    /** [active] 变成 false（换了登录）后不再继续 */
    suspend fun send(vehicle: Vehicle, request: ControlRequest, active: () -> Boolean): AppResult<Unit> {
        val vin = vehicle.vin
        val mine = occupy(vin, request.command) ?: return AppResult.Failure(AppError.Validation(i18n("vehicle_command_running")))
        try {
            when (val last = settleLast(vin, request.command)) {
                null, is Outcome.Failed, Outcome.NotReceived -> Unit
                Outcome.Done, Outcome.Unknown -> return last.toResult()
            }
            if (!active()) return ended()
            // 先记下再发：之后不管是断网还是页面关了，都知道有一条没有结果的指令
            unsettled.update { it + mine }
            val outcome = execute(vehicle, mine, request, active)
            if (outcome != Outcome.Unknown) forget(mine)
            return outcome.toResult()
        } finally {
            _running.update { list -> list.filterNot { it === mine } }
        }
    }

    /** 查上一次的结果，不会重新下发。没有等结果的指令时返回 null */
    suspend fun check(vin: String, command: ControlCommand): AppResult<Unit>? = settleLast(vin, command)?.toResult()

    private suspend fun settleLast(vin: String, command: ControlCommand): Outcome? {
        val last = unsettled.value.lastOrNull { it.vin == vin && it.command == command } ?: return null
        val outcome = when (val r = last.result()) {
            is AppResult.Failure -> if (r.error.isNotFound || r.error.isNotSent) Outcome.NotReceived else Outcome.Unknown
            is AppResult.Success -> r.value.outcome() ?: Outcome.Unknown
        }
        if (outcome != Outcome.Unknown) forget(last)
        return outcome
    }

    private suspend fun RunningCommand.result(): AppResult<CommandTicket> = channel?.result(vin, id) ?: AppResult.Failure(notSent(""))

    /** 只有确定没送出去才换下一个通道；可能已经送到的不换，否则车会收到两次 */
    private suspend fun deliver(vehicle: Vehicle, mine: RunningCommand, request: ControlRequest): AppResult<CommandTicket> {
        var last = notSent(i18n("vehicle_no_connection"))
        for (channel in channels) {
            if (channel.requires?.let { !vehicle.supports(it) } == true || !channel.available(mine.vin)) continue
            mine.channel = channel
            when (val r = channel.send(mine.vin, mine.id, request)) {
                is AppResult.Failure -> if (r.error.isNotSent) last = r.error else return r
                is AppResult.Success -> return r
            }
        }
        mine.channel = null
        return AppResult.Failure(last)
    }

    private suspend fun execute(vehicle: Vehicle, mine: RunningCommand, request: ControlRequest, active: () -> Boolean): Outcome {
        val sent = deliver(vehicle, mine, request)
        // 一个通道都没送出去
        if (mine.channel == null) return Outcome.Failed((sent as AppResult.Failure).error)
        val doubt = (sent as? AppResult.Failure)?.error
        when (sent) {
            is AppResult.Failure -> if (!sent.error.maybeDelivered) return Outcome.Failed(sent.error)
            is AppResult.Success -> {
                mine.id = sent.value.id
                sent.value.outcome()?.let { return it }
            }
        }
        val result = poll(intervalMs = 1_000, timeoutMs = if (doubt == null) RESULT_TIMEOUT_MS else DOUBT_TIMEOUT_MS) {
            if (!active()) return@poll PollStep.Done(Outcome.Failed(AppError.Unauthorized()))
            when (val r = mine.result()) {
                is AppResult.Success -> r.value.outcome()?.let { PollStep.Done(it) } ?: PollStep.Continue
                is AppResult.Failure -> when {
                    // 服务端没有这条指令：确实没送到，是真的失败
                    doubt != null && r.error.isNotFound -> PollStep.Done(Outcome.Failed(doubt))
                    // 查询时断一下网不代表指令失败
                    r.error.maybeDelivered -> PollStep.Continue
                    else -> PollStep.Done(Outcome.Unknown)
                }
            }
        }
        return (result as? AppResult.Success)?.value ?: Outcome.Unknown
    }

    /** 同一辆车的同一条指令正在执行时返回 null */
    private fun occupy(vin: String, command: ControlCommand): RunningCommand? {
        val mine = RunningCommand(vin, command)
        val before = _running.getAndUpdate { list -> if (command in list.of(vin)) list else list + mine }
        return mine.takeUnless { command in before.of(vin) }
    }

    private fun forget(command: RunningCommand) = unsettled.update { list -> list.filterNot { it === command } }

    private fun ended() = AppResult.Failure(AppError.Unauthorized())

    private sealed interface Outcome {
        data object Done : Outcome
        data class Failed(val error: AppError) : Outcome
        data object NotReceived : Outcome
        data object Unknown : Outcome

        fun toResult(): AppResult<Unit> = when (this) {
            Done -> AppResult.Success(Unit)
            is Failed -> AppResult.Failure(error)
            NotReceived -> AppResult.Failure(AppError.Platform("command_not_received", i18n("vehicle_command_not_received")))
            Unknown -> AppResult.Failure(AppError.Platform(COMMAND_UNKNOWN, i18n("vehicle_command_unknown")))
        }
    }

    /** 还在执行时为 null */
    private fun CommandTicket.outcome(): Outcome? = when (state) {
        CommandState.PENDING -> null
        CommandState.SUCCESS -> Outcome.Done
        CommandState.FAILED -> Outcome.Failed(AppError.Platform("command_failed", message.ifBlank { i18n("vehicle_command_failed") }))
    }

    private val AppError.isNotFound: Boolean get() = (this is AppError.Business && code == NOT_FOUND) || (this is AppError.Http && status == 404)

    /** 请求可能已经到了服务端：断网、超时、服务端出错、回复看不懂。明确拒绝的（参数错误、没有权限）不算 */
    private val AppError.maybeDelivered: Boolean
        get() = when (this) {
            is AppError.Network -> (cause as? NetworkException)?.retryable != false
            is AppError.Http -> status >= 500
            is AppError.Parse, is AppError.Unknown -> true
            else -> false
        }

    private companion object {
        const val RESULT_TIMEOUT_MS = 30_000L
        /** 下发时就断网了，不让用户等满 30 秒 */
        const val DOUBT_TIMEOUT_MS = 8_000L
    }
}
