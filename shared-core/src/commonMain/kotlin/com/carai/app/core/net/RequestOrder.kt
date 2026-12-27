package com.carai.app.core.net

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.updateAndGet

/**
 * 同一份数据可能有几个请求同时在路上。按「发出的先后」决定谁能写，旧请求的结果晚到时不会盖掉新的：
 * ```
 * val ticket = order.start()                                    // 发请求之前
 * repo.status(vin).onSuccess { if (order.accept(vin, ticket)) state.value = it }
 * ```
 * 本地直接改了数据（标为已读、绑定车辆）也算一次写入：`accept(key, start())`，之前发出的刷新随即作废。
 * 比较的是请求的先后，不是手机时间。接口带了可靠的版本号时应当比较版本号，不需要它。
 */
class RequestOrder {
    private val last = MutableStateFlow(0L)
    private val accepted = MutableStateFlow(emptyMap<String, Long>())

    fun start(): Long = last.updateAndGet { it + 1 }

    /** [key] 区分不同的数据，如车架号。已经写过更晚发出的结果时返回 false */
    fun accept(key: String, ticket: Long): Boolean {
        val before = accepted.getAndUpdate { if ((it[key] ?: 0) < ticket) it + (key to ticket) else it }
        return (before[key] ?: 0) < ticket
    }
}
