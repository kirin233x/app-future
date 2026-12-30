package com.carai.app.domain.carsale

import com.carai.app.core.cache.KeptData
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.session.SessionManager
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.StateFlow

/**
 * 我的整车订单，全 App 只有这一份：爱车页、车库、订单页都读它，进页面不重新请求，下拉才刷新。
 * 退出或重新登录时清空
 */
class CarOrders(private val repo: CarSaleRepository, private val session: SessionManager, clock: AppClock, language: () -> Any?) {
    private val kept = KeptData({ session.loginId to language() }, clock) { repo.orders() }

    /** 还在等的，新的在前 */
    val waiting: StateFlow<List<CarOrder>> = kept.view { list -> list.orEmpty().filter { it.waiting } }

    private var login = session.loginId

    init {
        session.addListener { s -> if (s?.loginId != login) { login = s?.loginId; kept.clear() } }
    }

    /** 没登录时没有订单，不发请求 */
    suspend fun ensure(): AppResult<List<CarOrder>> = if (session.loginId == null) AppResult.Success(emptyList()) else kept.ensure()

    suspend fun refresh(): AppResult<List<CarOrder>> = if (session.loginId == null) AppResult.Success(emptyList()) else kept.refresh()

    /** 看得见时在后台静默更新，见 [KeptData.freshen] */
    suspend fun freshen(maxAgeMillis: Long): AppResult<List<CarOrder>> = if (session.loginId == null) AppResult.Success(emptyList()) else kept.freshen(maxAgeMillis)

    /** 打开了付款、合同等网页，回来时状态可能已经变了 */
    fun expire() = kept.expire()

    /** 本地已经有的那张 */
    fun find(id: String): CarOrder? = kept.current?.firstOrNull { it.id == id }

    /** 重新取一张订单，同时更新列表里的那一张；[id] 可能来自外部，格式不对的不发请求 */
    suspend fun load(id: String): AppResult<CarOrder> {
        if (!ID.matches(id)) return AppResult.Failure(AppError.Validation(i18n("car_sale_order_not_found")))
        val loginId = session.loginId
        return repo.order(id).onSuccess { order ->
            if (session.loginId == loginId) kept.update { list -> list.map { if (it.id == order.id) order else it } }
        }
    }

    private companion object { val ID = Regex("[A-Za-z0-9_-]{1,64}") }
}
