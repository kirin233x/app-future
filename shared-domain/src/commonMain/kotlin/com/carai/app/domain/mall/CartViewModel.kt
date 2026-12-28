package com.carai.app.domain.mall

import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onFailure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [items] 里的数量已经是用户改过的；[saving]：还有数量没存到服务端 */
data class CartUiState(val items: List<CartItem>? = null, val selected: Set<String> = emptySet(), val saving: Boolean = false, val error: AppError? = null) {
    private val chosen: List<CartItem> get() = items.orEmpty().filter { it.id in selected }
    val totalCents: Long get() = chosen.sumOf { it.unitCents * it.count }
    val totalPoints: Long get() = chosen.sumOf { it.points * it.count }
    val allSelected: Boolean get() = selected.isNotEmpty() && selected.size == items.orEmpty().count { it.available }
    /** 数量没存完就结算，会按旧的数量下单 */
    val canCheckout: Boolean get() = selected.isNotEmpty() && !saving
}

/** 购物车页：勾选和改数量。商品在 [CartManager]，这里只有本页自己的状态 */
class CartViewModel(private val scope: CoroutineScope, private val cart: CartManager) {
    /** 记没勾的：默认全选，新加进来的也是选中的 */
    private data class Local(val unselected: Set<String> = emptySet(), val counts: Map<String, Int> = emptyMap(), val error: AppError? = null)

    private val local = MutableStateFlow(Local())
    val state: StateFlow<CartUiState> = combine(cart.state, local) { c, l ->
        val items = c.items?.map { i -> l.counts[i.id]?.let { i.copy(count = it) } ?: i }
        CartUiState(items, items.orEmpty().filter { it.available && it.id !in l.unselected }.map { it.id }.toSet(), l.counts.isNotEmpty(), l.error)
    }.stateIn(scope, SharingStarted.Eagerly, CartUiState())

    private var loading: Job? = null

    init { load() }

    fun load() {
        loading?.cancel()
        local.update { it.copy(error = null) }
        loading = scope.launch { cart.refresh().onFailure { e -> local.update { it.copy(error = e) } } }
    }

    fun toggle(itemId: String) = local.update { it.copy(unselected = if (itemId in it.unselected) it.unselected - itemId else it.unselected + itemId) }

    fun toggleAll() {
        val s = state.value
        local.update { it.copy(unselected = if (s.allSelected) s.selected else emptySet()) }
    }

    /**
     * 界面立即变，再存到服务端。连着点加号时，上一次还没存完就只记下新的数量，存完接着存最后的那个；失败时退回服务端的数量。
     * 离开页面也会存完；中途退出或换了账号就停下，剩下的不再提交。
     */
    suspend fun setCount(itemId: String, count: Int): AppResult<Unit> {
        val loginId = cart.state.value.loginId
        val busy = itemId in local.value.counts
        local.update { it.copy(counts = it.counts + (itemId to count)) }
        if (busy) return AppResult.Success(Unit)
        return withContext(NonCancellable) {
            var sent: Int
            var result: AppResult<Unit>
            do {
                sent = local.value.counts.getValue(itemId)
                result = cart.setCount(itemId, sent, loginId)
            } while (result is AppResult.Success && local.value.counts[itemId] != sent)
            local.update { it.copy(counts = it.counts - itemId) }
            result
        }
    }

    suspend fun remove(itemIds: Set<String>): AppResult<Unit> = cart.remove(itemIds.toList())
}
