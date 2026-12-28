package com.carai.app.core.badge

import com.carai.app.core.recent.SeenRecords
import com.carai.app.core.util.Formats
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** 一个位置的角标：数字优先，没有数字才显示红点 */
data class BadgeValue(val count: Int = 0, val dot: Boolean = false) {
    /** 组件的 badge 参数：数字、"" 是红点、null 不显示 */
    val text: String? get() = Formats.badge(count) ?: if (dot) "" else null
}

/**
 * 红点树（`core.badges`）。叶子用路径登记，如 `me/messages`；上级 `me` 的角标由下面所有叶子算出来，不用自己维护。
 * 数字直接跟着业务的未读数走，这里不另存一份；同一条路径只登记一次，再登记是替换，所以不会重复计数。
 * ```
 * core.badges.count("me/messages", messages.unreadTotal)     // 未读数
 * core.badges.news("assistant")                              // 新功能，打开过就消失
 * val badge by remember { core.badges.of("me") }.collectAsState(BadgeValue())
 * ```
 */
class BadgeTree(private val seen: SeenRecords) {
    private val leaves = MutableStateFlow<Map<String, Flow<BadgeValue>>>(emptyMap())
    private val news = HashMap<String, Int>()

    fun count(path: String, count: Flow<Int>) = put(path, count.map { BadgeValue(count = it.coerceAtLeast(0)) })

    /** 新功能红点，直到用户打开过（[opened]）。[version] 加一会重新出现 */
    fun news(path: String, version: Int = 1) {
        news[path] = version
        put(path, seen.changes.map { BadgeValue(dot = seen.isNew(id(path), version)) })
    }

    /** 用户打开了这个新功能，不管从哪个入口 */
    fun opened(path: String) { news[path]?.let { seen.mark(id(path), it) } }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun of(path: String): Flow<BadgeValue> = leaves
        .map { all -> all.filterKeys { it == path || it.startsWith("$path/") } }.distinctUntilChanged()
        .flatMapLatest { mine ->
            if (mine.isEmpty()) flowOf(BadgeValue())
            else combine(mine.values.toList()) { all -> BadgeValue(all.sumOf { it.count }, all.any { it.dot }) }
        }.distinctUntilChanged()

    private fun put(path: String, value: Flow<BadgeValue>) = leaves.update { it + (path to value) }
    private fun id(path: String) = "badge.$path"
}
