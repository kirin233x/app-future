package com.carai.app.domain.user

import com.carai.app.domain.contract.ViewedItem
import com.carai.app.domain.contract.BrowsingApi
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 浏览记录：只存在本机，按账号隔离，新的在前、去重、最多 [MAX] 条 */
class BrowsingHistory(private val kv: KeyValueStore, private val clock: AppClock, private val session: SessionManager) : BrowsingApi {
    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<ViewedItem>> = _items.asStateFlow()

    init { session.addListener { _items.value = read() } }

    override fun record(item: ViewedItem) =
        save((listOf(item.copy(title = item.title.take(MAX_TITLE), viewedAtMillis = clock.nowMillis())) + _items.value.filterNot { it.key == item.key }).take(MAX))

    fun remove(item: ViewedItem) = save(_items.value.filterNot { it.key == item.key })
    fun clear() = save(emptyList())

    private fun storeKey() = "browsing.${session.current?.user?.id ?: "guest"}"
    private fun read(): List<ViewedItem> = kv.getObject<List<ViewedItem>>(storeKey()).orEmpty()

    private fun save(list: List<ViewedItem>) {
        _items.value = list
        if (list.isEmpty()) kv.remove(storeKey()) else kv.putObject(storeKey(), list)
    }

    companion object {
        const val MAX = 100
        private const val MAX_TITLE = 60
    }
}
