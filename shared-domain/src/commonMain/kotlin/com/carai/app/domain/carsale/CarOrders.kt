package com.carai.app.domain.carsale

import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.OrderedState
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.StateFlow

/** 我的整车订单，全 App 只有这一份：爱车页、订单页都读它。退出或重新登录时清空 */
class CarOrders(private val repo: CarSaleRepository, private val session: SessionManager) {
    private data class State(val login: Long?, val orders: List<CarOrder> = emptyList())

    private val data = OrderedState(State(session.loginId))

    /** 还在等的，新的在前 */
    val waiting: StateFlow<List<CarOrder>> = data.view { s -> s.orders.filter { it.waiting } }

    init {
        session.addListener { s -> if (s?.loginId != data.value.login) data.update { State(s?.loginId) } }
    }

    /** 没登录时没有订单，不发请求 */
    suspend fun refresh(): AppResult<List<CarOrder>> {
        val login = session.loginId ?: return AppResult.Success(emptyList())
        val ticket = data.start()
        return repo.orders().onSuccess { list -> data.commit(LIST, ticket) { if (it.login == login) it.copy(orders = list) else null } }
    }

    /** 取一张订单，同时更新列表里的那一张。从链接进来时列表可能还没有；[id] 可能来自外部，格式不对的不发请求 */
    suspend fun load(id: String): AppResult<CarOrder> {
        if (!ID.matches(id)) return AppResult.Failure(AppError.Validation(i18n("car_sale_order_not_found")))
        val login = session.loginId
        val ticket = data.start()
        return repo.order(id).onSuccess { order ->
            data.commit(LIST, ticket) { s -> if (s.login == login) s.copy(orders = s.orders.map { if (it.id == order.id) order else it }) else null }
        }
    }

    private companion object {
        const val LIST = "orders"
        val ID = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
