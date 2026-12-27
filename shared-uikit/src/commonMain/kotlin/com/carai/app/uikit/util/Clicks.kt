package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.core.util.Debouncer
import com.carai.app.core.util.Throttler
import com.carai.app.uikit.page.Kit
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.composed
import com.tencent.kuikly.compose.ui.semantics.Role

internal fun nowMillis(): Long = if (Kit.isInstalled) Kit.core.clock.nowMillis() else 0L

/** 防连点：[intervalMs] 内只响应第一次点击（下单、控车指令等） */
fun Modifier.throttleClick(intervalMs: Long = 600, enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val throttler = remember(intervalMs) { Throttler(intervalMs) { nowMillis() } }
    a11yClickable(enabled, Role.Button) { if (throttler.tryAcquire()) onClick() }
}

/**
 * 防抖：最后一次调用后 [waitMs] 才执行（搜索联想、输入校验）。跟随组合生命周期自动取消。
 * ```
 * val debounce = rememberDebouncer(300)
 * AppTextField(q, { q = it; debounce { search(it) } }, "搜索")
 * ```
 */
@Composable
fun rememberDebouncer(waitMs: Long = 300): (suspend () -> Unit) -> Unit {
    val scope = rememberCoroutineScope()
    val debouncer = remember(waitMs) { Debouncer(scope, waitMs) }
    DisposableEffect(debouncer) { onDispose { debouncer.cancel() } }
    return remember(debouncer) { { action -> debouncer.submit(action) } }
}

/** 节流函数（非点击场景，如滚动埋点）：[intervalMs] 内最多执行一次 */
@Composable
fun rememberThrottler(intervalMs: Long = 500): (() -> Unit) -> Unit {
    val throttler = remember(intervalMs) { Throttler(intervalMs) { nowMillis() } }
    return remember(throttler) { { action -> if (throttler.tryAcquire()) action() } }
}
