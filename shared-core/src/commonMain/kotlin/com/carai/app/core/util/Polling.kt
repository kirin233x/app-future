package com.carai.app.core.util

import com.carai.app.core.i18n.tr
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** 一次轮询的结果 */
sealed interface PollStep<out T> {
    data class Done<T>(val value: T) : PollStep<T>
    data class Fail(val error: AppError) : PollStep<Nothing>
    /** 还没结束，继续轮询 */
    data object Continue : PollStep<Nothing>
}

/**
 * 轮询直到完成、失败或超时（控车指令结果、充电状态、支付结果）。超时返回 `AppError.Platform("timeout", timeoutMessage)`。
 *
 * ```
 * poll(intervalMs = 2_000, timeoutMs = 30_000) { repo.commandStatus(id).toPollStep() }
 * ```
 * 用 `delay` 计时（单测里 runTest 虚拟时间可直接跳过）。协程取消会立刻停止。
 */
suspend fun <T> poll(
    intervalMs: Long,
    timeoutMs: Long,
    initialDelayMs: Long = 0,
    timeoutMessage: String = tr("操作超时，请稍后查看结果", "Timed out. Check the result later."),
    step: suspend (attempt: Int) -> PollStep<T>,
): AppResult<T> {
    val result = withTimeoutOrNull(timeoutMs) {
        if (initialDelayMs > 0) delay(initialDelayMs)
        var attempt = 0
        while (true) {
            when (val s = step(attempt++)) {
                is PollStep.Done -> return@withTimeoutOrNull AppResult.Success(s.value)
                is PollStep.Fail -> return@withTimeoutOrNull AppResult.Failure(s.error)
                PollStep.Continue -> delay(intervalMs)
            }
        }
        @Suppress("UNREACHABLE_CODE")
        null
    }
    return result ?: AppResult.Failure(AppError.Platform("timeout", timeoutMessage))
}
