package com.carai.app.domain.user

import com.carai.app.domain.contract.ViewedItem
import com.carai.app.core.net.OrderedState
import com.carai.app.domain.contract.BrowsingApi
import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.StateFlow

/** 浏览记录：只存在本机，按账号隔离，新的在前、去重、最多 [MAX] 条 */
class BrowsingHistory(private val accounts: AccountStores, private val clock: AppClock, private val session: SessionManager) : BrowsingApi {
    /** 记录和它存在哪里（谁的）放在一起换，换账号时不会写到别人那里 */
    private data class State(val kv: KeyValueStore, val items: List<ViewedItem>)

    private val data = OrderedState(read())
    val items: StateFlow<List<ViewedItem>> = data.view { it.items }

    init { session.addListener { data.update { read() } } }

    override fun record(item: ViewedItem) {
        val new = item.copy(title = item.title.take(MAX_TITLE), viewedAtMillis = clock.nowMillis())
        change { list -> (listOf(new) + list.filterNot { it.key == item.key }).take(MAX) }
    }

    fun remove(item: ViewedItem) = change { list -> list.filterNot { it.key == item.key } }
    fun clear() = change { emptyList() }

    private fun read(): State {
        val kv = accounts.of(session.current?.user?.id)
        return State(kv, kv.getObject<List<ViewedItem>>(KEY).orEmpty())
    }

    private fun change(items: (List<ViewedItem>) -> List<ViewedItem>) {
        data.update { it.copy(items = items(it.items)) }
        data.settled({ it }) { s -> if (s.items.isEmpty()) s.kv.remove(KEY) else s.kv.putObject(KEY, s.items) }
    }

    companion object {
        const val MAX = 100
        private const val KEY = "browsing"
        private const val MAX_TITLE = 60
    }
}
