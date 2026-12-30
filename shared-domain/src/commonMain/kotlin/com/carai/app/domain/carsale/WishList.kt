package com.carai.app.domain.carsale

import com.carai.app.core.net.OrderedState
import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Ids
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** 心愿单里的一套配置。[savedCents] 是保存时的总价，用来提示降价 */
@Serializable
data class WishItem(val id: String, val config: CarConfig, val savedCents: Long = 0, val savedAtMillis: Long = 0)

/** 现在比保存时便宜了多少；没便宜、或因为选项下架换过配置时为 null */
fun WishItem.savedAmount(quote: ConfigQuote): Long? = (savedCents - quote.totalCents).takeIf { it > 0 && !quote.changed }

/**
 * 心愿单：选好了、还没下单的配置。只存在本机，按账号隔离，新的在前，同一套配置只留一份，最多 [MAX] 条。
 * 后端有接口后改成读写接口，页面不用动
 */
class WishList(private val accounts: AccountStores, private val clock: AppClock, private val session: SessionManager) {
    /** 内容和它存在哪里（谁的）放在一起换，换账号时不会写到别人那里 */
    private data class State(val kv: KeyValueStore, val items: List<WishItem>)

    private val data = OrderedState(read())
    val items: StateFlow<List<WishItem>> = data.view { it.items }

    init { session.addListener { data.update { read() } } }

    fun find(id: String): WishItem? = items.value.firstOrNull { it.id == id }

    fun contains(config: CarConfig): Boolean = items.value.any { it.config == config }

    /** [replaceId] 是正在修改的那一条，改完放回原来的位置 */
    fun save(quote: ConfigQuote, replaceId: String? = null) = change { list ->
        val at = list.indexOfFirst { it.id == replaceId }
        val item = WishItem(if (at >= 0) list[at].id else Ids.uuid(), quote.config, quote.totalCents, clock.nowMillis())
        val rest = list.filterNot { it.id == item.id || it.config == quote.config }
        val index = if (at >= 0) at.coerceAtMost(rest.size) else 0
        (rest.take(index) + item + rest.drop(index)).take(MAX)
    }

    fun remove(id: String) = change { list -> list.filterNot { it.id == id } }

    private fun read(): State {
        val kv = accounts.of(session.current?.user?.id)
        return State(kv, kv.getObject<List<WishItem>>(KEY).orEmpty())
    }

    private fun change(items: (List<WishItem>) -> List<WishItem>) {
        data.update { it.copy(items = items(it.items)) }
        data.settled({ it }) { s -> if (s.items.isEmpty()) s.kv.remove(KEY) else s.kv.putObject(KEY, s.items) }
    }

    companion object {
        const val MAX = 20
        private const val KEY = "car_sale.wishes"
    }
}
