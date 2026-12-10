package com.carai.app.core.time

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

/**
 * 时间源。业务代码不要直接调用 Clock.System.now()，统一注入 AppClock，单测里用 [FixedClock] 控制时间。
 */
interface AppClock {
    fun now(): Instant
    fun nowMillis(): Long = now().toEpochMilliseconds()
}

object SystemClock : AppClock {
    override fun now(): Instant = Clock.System.now()
}

class FixedClock(var current: Instant) : AppClock {
    override fun now(): Instant = current
    fun advanceMillis(ms: Long) {
        current = Instant.fromEpochMilliseconds(current.toEpochMilliseconds() + ms)
    }
}
