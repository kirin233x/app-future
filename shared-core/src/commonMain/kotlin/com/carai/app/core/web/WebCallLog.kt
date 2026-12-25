package com.carai.app.core.web

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 网页调用过的一个方法，联调时查为什么失败。不记参数和返回值，里面可能有用户数据。
 * @param code 成功为 "ok"，失败是给网页的错误码
 * @param detail 不能告诉网页的原因，如「没有权限，需要 account」
 */
data class WebCallRecord(val timeMillis: Long, val origin: String, val scene: String, val method: String, val code: String, val detail: String = "")

/** 最近的网页调用，只在内存里 */
class WebCallLog {
    private val _records = MutableStateFlow<List<WebCallRecord>>(emptyList())
    /** 新的在前 */
    val records: StateFlow<List<WebCallRecord>> = _records.asStateFlow()

    internal fun add(r: WebCallRecord) { _records.value = (listOf(r) + _records.value).take(MAX) }
    fun clear() { _records.value = emptyList() }

    private companion object { const val MAX = 50 }
}
