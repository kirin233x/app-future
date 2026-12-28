package com.carai.app.domain.vehicle

import com.carai.app.core.result.AppError
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.Session
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * 一次控车操作的记录，从发出之前记到有结果。三个编号不要混用：
 * - [id] 用户的这一次操作（[ControlOrder.operationId]），一直不变，查结果按它找；
 * - [idempotencyKey] 发给服务端防重复执行的。一次操作最多下发一次，网络层重试、换通道都还是这一次，所以就用 [id]；
 * - [serverId] 服务端受理后给的编号，没有受理（或回复丢了）时为 null。
 */
@Serializable
internal data class CommandOperation(
    val id: String,
    val loginId: Long?,
    val userId: String?,
    val vin: String,
    val request: ControlRequest,
    val startedAt: Long,
    /** 交给了哪个通道，结果只能回那里查；空的表示还没有交给任何通道 */
    val channel: String = "",
    val serverId: String? = null,
    /** 之后又控制过同一个东西（开空调之后关过）：这次的结果不能说明现在的状态 */
    val superseded: Boolean = false,
    /** 没弄清楚结果时用户又点了同样的，那几次操作的 [id]：它们没有另外下发，结果就是这一次的 */
    val joined: Set<String> = emptySet(),
    /** 明确的结果，写上以后不再改变；null 表示还不知道 */
    @Transient val outcome: CommandOutcome? = null,
) {
    val idempotencyKey: String get() = id
}

internal sealed interface CommandOutcome {
    data object Done : CommandOutcome
    data class Failed(val error: AppError) : CommandOutcome
    /** 服务端和车都没有收到 */
    data object NotReceived : CommandOutcome
}

/** 控制的是同一个东西：开锁和上锁、空调开和关。同一辆车上这一组同时只能执行一条 */
internal val ControlCommand.sameTarget: Set<ControlCommand> get() = PAIRS.firstOrNull { this in it } ?: setOf(this)

private val PAIRS = listOf(
    setOf(ControlCommand.LOCK, ControlCommand.UNLOCK),
    setOf(ControlCommand.AC_ON, ControlCommand.AC_OFF),
    setOf(ControlCommand.WINDOW_OPEN, ControlCommand.WINDOW_CLOSE),
    setOf(ControlCommand.TRUNK_OPEN, ControlCommand.TRUNK_CLOSE),
) + VehicleFeature.entries.map { setOf(it.on, it.off) }

/**
 * 全部控车操作的记录，查结果只看这里。
 * 没有结果的写在本地，App 被系统结束后再打开仍然知道；有结果的只留在内存里，[KEEP_MS] 或 [CAPACITY] 条之后丢掉，
 * **丢掉之后再问就是「不知道」，不能当成成功**。退出登录时 [clear]。
 */
internal class CommandLedger(private val kv: KeyValueStore, private val clock: AppClock, session: Session?) {
    private val all = MutableStateFlow(
        // loginId 只在一次运行里有效，重启后还是这个账号就算同一次登录；退出时已经 clear 过
        kv.getObject<List<CommandOperation>>(KEY).orEmpty()
            .filter { it.userId == session?.user?.id && age(it) in 0 until UNSETTLED_KEEP_MS }.map { it.copy(loginId = session?.loginId) },
    )

    val changes: Flow<*> = all

    fun find(id: String): CommandOperation? =
        all.value.firstOrNull { it.id == id || id in it.joined }?.takeUnless { it.outcome != null && age(it) !in 0 until KEEP_MS }

    /** 这次登录对 [vin] 做过的，过了保留期限的不算 */
    fun of(loginId: Long?, vin: String): List<CommandOperation> =
        all.value.filter { it.loginId == loginId && it.vin == vin && age(it) in 0 until (if (it.outcome == null) UNSETTLED_KEEP_MS else KEEP_MS) }

    /** 和 [order] 控制同一个东西、还没有结果的，新的在前 */
    fun unsettledBefore(order: ControlOrder): List<CommandOperation> =
        all.value.filter { it.outcome == null && it.loginId == order.loginId && it.vin == order.vin && it.request.command in order.command.sameTarget }.reversed()

    /** 下发之前就记下：之后不管是断网、关页面还是进程没了，都知道有这一条 */
    fun open(order: ControlOrder, userId: String?): CommandOperation {
        val new = CommandOperation(order.operationId, order.loginId, userId, order.vin, ControlRequest(order.command, order.temperature), clock.nowMillis())
        edit { list ->
            val kept = list.filter { age(it) in 0 until (if (it.outcome == null) UNSETTLED_KEEP_MS else KEEP_MS) }
                .map { if (it.vin == new.vin && it.request.command in new.request.command.sameTarget) it.copy(superseded = true) else it }
            // 装不下时先丢有结果的
            val extra = (kept.size + 1 - CAPACITY).coerceAtLeast(0)
            kept - kept.sortedBy { it.outcome == null }.take(extra).toSet() + new
        }
        return new
    }

    /** 只改还在的：重新登录后旧操作不会又写进来 */
    fun change(id: String, change: (CommandOperation) -> CommandOperation) = edit { list -> list.map { if (it.id == id) change(it) else it } }

    /** 写上结果。几处同时查到时只有第一个算数，返回最终的那一个 */
    fun settle(id: String, outcome: CommandOutcome): CommandOutcome {
        change(id) { if (it.outcome == null) it.copy(outcome = outcome) else it }
        return find(id)?.outcome ?: outcome
    }

    fun drop(id: String) = edit { list -> list.filterNot { it.id == id } }

    fun clear() = edit { emptyList() }

    fun age(operation: CommandOperation): Long = clock.nowMillis() - operation.startedAt

    private fun edit(change: (List<CommandOperation>) -> List<CommandOperation>) {
        all.update(change)
        // 两条线程同时改时，后写的可能是旧的那份：写完发现又变了就再写一次
        do {
            val now = all.value
            val unsettled = now.filter { it.outcome == null }
            if (unsettled.isEmpty()) kv.remove(KEY) else kv.putObject(KEY, unsettled)
        } while (all.value !== now)
    }

    companion object {
        private const val KEY = "vehicle.operations"
        private const val CAPACITY = 50
        const val KEEP_MS = 10 * 60_000L
        private const val UNSETTLED_KEEP_MS = 24 * 3_600_000L
    }
}
