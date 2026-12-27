package com.carai.app.core.net

import com.carai.app.core.log.Logger
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/** 一项能力的熔断规则 */
class BreakerPolicy(
    /** 连续失败几次后暂停 */
    val failures: Int = 3,
    /** 暂停多久再试一次；每次试了还不行就翻倍，不超过 [maxCoolDownMs] */
    val coolDownMs: Long = 30_000,
    val maxCoolDownMs: Long = 10 * 60_000,
    /** 哪些错误算「服务不可用」。业务上的拒绝说明服务是通的，不能算 */
    val isOutage: (AppError) -> Boolean = { it is AppError.Network || it is AppError.Parse || it is AppError.Http && (it.status >= 500 || it.status == 429) },
)

data class BreakerState(
    val failures: Int = 0,
    /** 0 = 正常放行；否则在这个时刻之前直接失败 */
    val openUntilMs: Long = 0,
    val coolDownMs: Long = 0,
    /** 冷却到期，正有一个请求在试 */
    val probing: Boolean = false,
    /** 最近一次不可用的原因，只有错误类型和状态码 */
    val reason: String = "",
) {
    val isOpen: Boolean get() = openUntilMs > 0
}

/**
 * 熔断：一项能力连续不可用时先停一会儿，期间直接返回失败，让调用方马上走备用方案，不让用户每次都等到超时。
 * ```
 * private val breaker = core.breakers["assistant_cloud", POLICY]
 * when (val r = breaker.run { llm.chat(..) }) { is Failure -> 用本地回答 ... }
 * ```
 * 冷却到期后只放一个请求去试，成功就恢复，失败就再停更久；其他请求仍然直接失败。
 * 它**不会重试**任何请求。手机断网时的失败不计入：恢复联网后应该立即能用。
 */
class CircuitBreaker internal constructor(
    val name: String,
    private val policy: BreakerPolicy,
    private val clock: AppClock,
    private val online: () -> Boolean,
    private val onChange: (name: String, state: BreakerState) -> Unit,
) {
    private val _state = MutableStateFlow(BreakerState())
    val state: StateFlow<BreakerState> = _state.asStateFlow()

    suspend fun <T> run(block: suspend () -> AppResult<T>): AppResult<T> {
        val before = _state.getAndUpdate { if (it.isReadyToProbe()) it.copy(probing = true) else it }
        val probe = before.isReadyToProbe()
        if (before.isOpen && !probe) return AppResult.Failure(AppError.Platform(OPEN, i18n("core_unavailable")))
        var settled = false
        try {
            return block().also { settle(it.errorOrNull(), probe); settled = true }
        } finally {
            // 取消或抛异常：不算成功也不算失败，把试探的名额让出来
            if (probe && !settled) _state.update { it.copy(probing = false) }
        }
    }

    private fun BreakerState.isReadyToProbe() = isOpen && !probing && clock.nowMillis() >= openUntilMs

    private fun settle(error: AppError?, probe: Boolean) {
        val outage = error != null && policy.isOutage(error)
        if (outage && !online()) return _state.update { if (probe) it.copy(probing = false) else it }
        val old = _state.getAndUpdate { next(it, error.takeIf { outage }, probe) }
        val now = _state.value
        if (old.isOpen != now.isOpen || probe) onChange(name, now)
    }

    private fun next(s: BreakerState, outage: AppError?, probe: Boolean): BreakerState {
        // 熔断之前发出的请求现在才回来，不影响冷却
        if (s.isOpen && !probe) return s
        if (outage == null) return BreakerState()
        val failures = s.failures + 1
        val reason = if (outage is AppError.Http) "http_${outage.status}" else outage::class.simpleName.orEmpty().lowercase()
        if (!probe && failures < policy.failures) return s.copy(failures = failures, reason = reason)
        val coolDown = if (probe) (s.coolDownMs * 2).coerceAtMost(policy.maxCoolDownMs) else policy.coolDownMs
        return BreakerState(failures, clock.nowMillis() + coolDown, coolDown, reason = reason)
    }

    companion object {
        /** 熔断期间返回的 `AppError.Platform.code` */
        const val OPEN = "circuit_open"
    }
}

/** 正在熔断：重试也没用，界面应该换备用内容或隐藏，不要显示「点击重试」 */
val AppError.isCircuitOpen: Boolean get() = this is AppError.Platform && code == CircuitBreaker.OPEN

/** 全部熔断器，进程级：页面关掉再打开，状态还在 */
class CircuitBreakers(private val clock: AppClock, private val online: () -> Boolean, private val report: (name: String, state: BreakerState) -> Unit) {
    private val log = Logger("Breaker")
    private val all = MutableStateFlow<Map<String, CircuitBreaker>>(emptyMap())
    val states: Map<String, BreakerState> get() = all.value.mapValues { it.value.state.value }

    /** 同一个 [name] 总是同一个熔断器，规则以第一次的为准 */
    operator fun get(name: String, policy: BreakerPolicy = BreakerPolicy()): CircuitBreaker {
        all.update { if (name in it) it else it + (name to CircuitBreaker(name, policy, clock, online, ::changed)) }
        return all.value.getValue(name)
    }

    private fun changed(name: String, state: BreakerState) {
        log.w(if (state.isOpen) "$name 停用 ${state.coolDownMs / 1000}s：${state.reason}" else "$name 恢复")
        report(name, state)
    }
}
