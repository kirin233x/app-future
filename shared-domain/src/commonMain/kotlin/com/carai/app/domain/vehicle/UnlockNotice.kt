package com.carai.app.domain.vehicle

import com.carai.app.core.crypto.Digest
import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable

/** 什么时候提醒，阈值都在这里 */
internal object UnlockNoticeRule {
    /** [WINDOW_MS] 内有这么多次明确失败才提醒 */
    const val FAILURES = 2
    /** 不能比 [CommandLedger.KEEP_MS] 长，再早的本机记录已经没有了 */
    const val WINDOW_MS = CommandLedger.KEEP_MS
    /** 用户关掉以后多久不再提醒 */
    const val SILENCE_MS = 24 * 3_600_000L
}

/** 解锁连续失败的提醒。[failedAt] 是哪几次，[cause] 为 null 表示原因还不能确定 */
class UnlockNotice internal constructor(val failedAt: List<Long>, val cause: CommandCause?, internal val expiresAt: Long)

/**
 * 只在手机上的计数，不上报。每个数要和它的分母一起看：
 * 被抑制、展示占 [eligible]；其余占 [shown]。[laterSuccess] 只说明后来成功过，**不能当成是提醒的功劳**。
 */
@Serializable
data class NoticeStats(
    val eligible: Int = 0, val suppressed: Int = 0, val shown: Int = 0, val closed: Int = 0,
    val solved: Int = 0, val unsolved: Int = 0, val wrong: Int = 0, val laterSuccess: Int = 0,
)

/** 用户对提醒的反馈 */
enum class NoticeFeedback { SOLVED, UNSOLVED, WRONG }

/**
 * 在 App 里解锁连续失败时，在爱车页和车辆控制页放一张提醒。默认关闭，每个账号自己打开；不联网、不轮询、不控车。
 *
 * 只数 [VehicleManager.traces]：这次登录、这部手机、当前车发出并且明确失败的。等不到结果的、合并的点击、别人的操作都不在里面。
 * 成功了、过了时间、关掉开关、换车、退出登录、收回授权，马上撤掉。
 */
class UnlockNoticeCenter(
    private val vehicles: VehicleManager, private val session: SessionManager, private val accounts: AccountStores, private val clock: AppClock,
    /** 远程开关，出问题时整个关掉 */
    private val available: Flow<Boolean>,
) {
    private data class Owner(val userId: String, val loginId: Long, val vin: String, val access: String)

    private var owner: Owner? = null
    /**
     * 已经提醒过、或者决定不提醒的那几次（编号 → 时间），不会再用来触发。换车不清，切回来才不会再提醒一遍；重新登录才清。
     * 超出 [UnlockNoticeRule.WINDOW_MS] 的不会再被数到，最多留账本能装下的条数，更早的账本里也没有了
     */
    private var handled = mapOf<String, Long>()
    private var handledFor: Long? = null
    internal val remembered: Int get() = handled.size
    /** 最近一次提醒里最后那次失败的时间，等着看后来有没有成功 */
    private var waitingSuccessAfter: Long? = null

    private val _enabled = MutableStateFlow(store(session.current?.user?.id).getBoolean(ENABLED, false))
    /** 用户有没有打开提醒 */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _notice = MutableStateFlow<UnlockNotice?>(null)
    val notice: StateFlow<UnlockNotice?> = _notice.asStateFlow()

    /** 当前账号的计数 */
    val stats: NoticeStats get() = mine().getObject<NoticeStats>(STATS) ?: NoticeStats()

    fun setEnabled(on: Boolean) {
        mine().putBoolean(ENABLED, on)
        _enabled.value = on
        if (!on) _notice.value = null
    }

    /** 关掉这一张，一天内不再提醒。用户自己来问不受影响 */
    fun close() = end { it.copy(closed = it.closed + 1) }.also { silence() }

    fun feedback(what: NoticeFeedback) {
        end {
            when (what) {
                NoticeFeedback.SOLVED -> it.copy(solved = it.solved + 1)
                NoticeFeedback.UNSOLVED -> it.copy(unsolved = it.unsolved + 1)
                NoticeFeedback.WRONG -> it.copy(wrong = it.wrong + 1)
            }
        }
        if (what == NoticeFeedback.WRONG) silence()
    }

    /** 由启动任务一直运行 */
    suspend fun run() = combine(available, session.state, vehicles.garage, vehicles.traceChanges, enabled) { on, _, _, _, _ -> on }.collectLatest { on ->
        check(on)
        while (true) {
            val left = (_notice.value ?: break).expiresAt - clock.nowMillis()
            delay(left.coerceAtLeast(0) + 1)
            check(on)
        }
    }

    private fun check(on: Boolean) {
        val now = clock.nowMillis()
        val next = current(now)
        if (next != owner) {
            if (next?.userId != owner?.userId) _enabled.value = store(next?.userId ?: session.current?.user?.id).getBoolean(ENABLED, false)
            if (next != null && next.loginId != handledFor) { handled = emptyMap(); handledFor = next.loginId }
            owner = next
            waitingSuccessAfter = null
            _notice.value = null
        }
        handled = handled.filterValues { it >= now - UnlockNoticeRule.WINDOW_MS }
        // 没有打开就什么都不看，也不计数
        if (!on || next == null || !_enabled.value) { _notice.value = null; return }

        val unlocks = vehicles.traces().filter { it.command == ControlCommand.UNLOCK }
        val succeeded = unlocks.filter { it.result == CommandResult.SUCCEEDED }.maxOfOrNull { it.at } ?: 0
        waitingSuccessAfter?.takeIf { succeeded > it }?.let {
            waitingSuccessAfter = null
            count { it.copy(laterSuccess = it.laterSuccess + 1) }
            _notice.value = null
        }
        _notice.value?.takeIf { now > it.expiresAt }?.let { _notice.value = null }
        val failures = unlocks.filter { it.result == CommandResult.FAILED && it.at > succeeded && it.at in now - UnlockNoticeRule.WINDOW_MS..now && it.operationId !in handled }.sortedBy { it.at }
        // 提醒还在时又失败的，是同一个问题，不留着凑下一张
        val open = _notice.value != null
        if (!open && failures.size < UnlockNoticeRule.FAILURES) return
        handled = (handled + failures.map { it.operationId to it.at }).entries.toList().takeLast(CommandLedger.CAPACITY).associate { it.key to it.value }
        if (open) return
        val silent = now < mine().getLong(silentKey(next.vin), 0)
        count { it.copy(eligible = it.eligible + 1, suppressed = it.suppressed + if (silent) 1 else 0, shown = it.shown + if (silent) 0 else 1) }
        if (silent) return
        waitingSuccessAfter = failures.last().at
        _notice.value = UnlockNotice(failures.map { it.at }, failures.map { it.cause }.distinct().singleOrNull(), failures.last().at + UnlockNoticeRule.WINDOW_MS)
    }

    private fun current(now: Long): Owner? {
        val s = session.current ?: return null
        val car = vehicles.garage.value.current?.takeIf { it.allows(SharePermission.CONTROL, now) && it.allows(SharePermission.RECORDS, now) } ?: return null
        return Owner(s.user.id, s.loginId, car.vin, vehicles.accessOf(car))
    }

    private fun end(change: (NoticeStats) -> NoticeStats) {
        if (_notice.value == null) return
        count(change)
        _notice.value = null
    }

    private fun silence() { owner?.let { mine().putLong(silentKey(it.vin), clock.nowMillis() + UnlockNoticeRule.SILENCE_MS) } }
    private fun count(change: (NoticeStats) -> NoticeStats) = mine().putObject(STATS, change(stats))
    private fun mine(): KeyValueStore = store(owner?.userId ?: session.current?.user?.id)
    private fun store(userId: String?): KeyValueStore = accounts.of(userId)
    private fun silentKey(vin: String) = "$SILENT.${Digest.sha256Hex(vin).take(16)}"

    private companion object {
        const val ENABLED = "car.unlock_notice.enabled"
        const val STATS = "car.unlock_notice.stats"
        const val SILENT = "car.unlock_notice.silent_until"
    }
}
