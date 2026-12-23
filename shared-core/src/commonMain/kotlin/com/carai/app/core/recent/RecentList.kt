package com.carai.app.core.recent

import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 最近使用的文本，新的在前、去重、限量：搜索历史、最近城市、最近目的地。
 * ```
 * val history = graph.searchHistory("community")
 * history.add(keyword)            // 只在用户真正发起搜索时记录
 * history.items.collectAsState()
 * ```
 */
class RecentList(private val kv: KeyValueStore, private val name: String, private val max: Int = 10) {
    private val _items = MutableStateFlow(kv.getObject<List<String>>("recent.$name").orEmpty())
    val items: StateFlow<List<String>> = _items.asStateFlow()

    fun add(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        save((listOf(t) + _items.value.filterNot { it.equals(t, ignoreCase = true) }).take(max))
    }

    fun remove(text: String) = save(_items.value - text)
    fun clear() = save(emptyList())

    private fun save(list: List<String>) {
        _items.value = list
        if (list.isEmpty()) kv.remove("recent.$name") else kv.putObject("recent.$name", list)
    }
}
