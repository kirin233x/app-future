package com.carai.app.core.net

import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.updateAndGet

/**
 * 会被几个请求、几条线程更新的一份数据。按请求「发出的先后」决定谁能写，旧请求的结果晚到时不会盖掉新的。
 * 「能不能写」和「写进去」是一次原子操作，中间插不进别人：
 * ```
 * private val data = OrderedState(State())
 * val status = data.view { it.status }                                  // 给页面看的 StateFlow
 *
 * val ticket = data.start()                                             // 发请求之前
 * repo.status(vin).onSuccess { r -> data.commit(vin, ticket) { it.copy(status = r) } }
 * data.edit(GARAGE) { it.copy(vehicles = it.vehicles + new) }           // 本地改了数据，之前发出的请求随即作废
 * ```
 * 传进来的 `change` 可能执行多次，只能用参数算出新值：不写存储、不发请求、不通知别人。返回 null 表示不改（比如已经换了账号）。
 * 写存储、发通知放在成功之后，用 [value] 里最新的，写完再看一眼有没有又变了，见 [settled]。
 *
 * 比较的是请求的先后，不是手机时间。接口带了可靠的版本号时应当比较版本号，不需要它。
 */
class OrderedState<S>(initial: S) {
    /** 按对象比较：换下来又换回一样的内容，也算变过 */
    private class Slot<S>(val value: S, val written: Map<String, Long>)

    private val slot = MutableStateFlow(Slot(initial, emptyMap()))
    private val last = MutableStateFlow(0L)

    val value: S get() = slot.value.value

    fun start(): Long = last.updateAndGet { it + 1 }

    /** [key] 区分不同的数据，如车架号。已经写过更晚发出的结果时不写，返回 false */
    fun commit(key: String, ticket: Long, change: (S) -> S?): Boolean = replace { now ->
        if ((now.written[key] ?: 0) >= ticket) null else change(now.value)?.let { Slot(it, now.written + (key to ticket)) }
    }

    /** 本地的改动，不会因为有请求在路上而被拒绝 */
    fun edit(key: String, change: (S) -> S?): Boolean = replace { now -> change(now.value)?.let { Slot(it, now.written + (key to start())) } }

    /** 和请求无关的改动，如切换显示哪一辆车：不影响在路上的请求 */
    fun update(change: (S) -> S): Boolean = replace { now -> Slot(change(now.value), now.written) }

    private inline fun replace(next: (Slot<S>) -> Slot<S>?): Boolean {
        while (true) {
            val now = slot.value
            if (slot.compareAndSet(now, next(now) ?: return false)) return true
        }
    }

    /**
     * 把最新的值写到别处（存储、角标）。[pick] 取出要写的，返回 null 就不写。
     * 两条线程同时写时，后写完的可能拿的是旧值，所以写完发现又变了就再写一次，最后留下的一定是最新的
     */
    fun <T : Any> settled(pick: (S) -> T?, write: (T) -> Unit) {
        while (true) {
            val now = pick(value) ?: return
            write(now)
            if (pick(value) == now) return
        }
    }

    /** 其中一部分，给外面观察 */
    fun <T> view(pick: (S) -> T): StateFlow<T> = object : StateFlow<T> {
        override val value: T get() = pick(this@OrderedState.value)
        override val replayCache: List<T> get() = listOf(value)
        override suspend fun collect(collector: FlowCollector<T>): Nothing {
            slot.map { pick(it.value) }.distinctUntilChanged().collect(collector)
            error("StateFlow 不会结束")
        }
    }
}
