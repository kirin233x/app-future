package com.carai.app.core.perf

import com.carai.app.core.bridge.NativeChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.TimeSource

/**
 * 调用原生的次数和同步调用占用的时间（同步调用会卡住界面线程）。只累加，用两次读数的差看一段时间里的量。
 * 界面的绘制指令不经过这里，用 `scripts/perf.sh` 看。
 */
class BridgeStats {
    data class Totals(val calls: Int = 0, val syncMicros: Long = 0) {
        operator fun minus(o: Totals) = Totals(calls - o.calls, syncMicros - o.syncMicros)
    }

    private val totals = MutableStateFlow(Totals())
    val now: Totals get() = totals.value

    internal fun add(syncMicros: Long) = totals.update { Totals(it.calls + 1, it.syncMicros + syncMicros) }
}

/** 在通道上计数，不改变调用结果 */
class MeteredChannel(private val channel: NativeChannel, private val stats: BridgeStats) : NativeChannel {
    override fun callSync(module: String, method: String, params: String): String {
        val start = TimeSource.Monotonic.markNow()
        try {
            return channel.callSync(module, method, params)
        } finally {
            stats.add(start.elapsedNow().inWholeMicroseconds)
        }
    }

    override fun post(module: String, method: String, params: String) {
        stats.add(0)
        channel.post(module, method, params)
    }

    override fun call(module: String, method: String, params: String, onEvent: (String) -> Boolean): () -> Unit {
        stats.add(0)
        return channel.call(module, method, params, onEvent)
    }
}
