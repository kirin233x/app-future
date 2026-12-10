package com.carai.app.core.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 防抖：最后一次调用后 [waitMs] 内没有新调用才执行（搜索框输入联想）。
 * scope 用页面的协程作用域（Compose 里 rememberCoroutineScope()），保证回调在 Kuikly 线程。
 */
class Debouncer(private val scope: CoroutineScope, private val waitMs: Long) {
    private var job: Job? = null

    fun submit(action: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch {
            delay(waitMs)
            action()
        }
    }

    fun cancel() {
        job?.cancel()
    }
}

/** 节流：[intervalMs] 内只放行第一次（防按钮连点） */
class Throttler(private val intervalMs: Long, private val nowMillis: () -> Long) {
    private var last = Long.MIN_VALUE

    fun tryAcquire(): Boolean {
        val now = nowMillis()
        if (last != Long.MIN_VALUE && now - last < intervalMs) return false
        last = now
        return true
    }
}
