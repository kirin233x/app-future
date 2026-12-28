package com.carai.app.domain.mall

import com.carai.app.core.event.EventBus
import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.order.CreateOrderUseCase
import com.carai.app.domain.order.Order
import com.carai.app.domain.order.OrderChanged
import com.carai.app.domain.order.OrderCoupon
import com.carai.app.domain.order.Recipient
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/** 购物车里的一行：同一商品、同一规格只有一行。标题、图片、价格是服务端现查的，[available] = false 表示已下架 */
@Serializable
data class CartItem(
    val id: String,
    val productId: String,
    val title: String,
    val imageUrl: String,
    val spec: String = "",
    val count: Int = 1,
    val unitCents: Long = 0,
    val points: Long = 0,
    val available: Boolean = true,
)

/** 新加的在前 */
@Serializable
data class Cart(val items: List<CartItem> = emptyList())

@Serializable
data class AddToCartRequest(val productId: String, val spec: String, val count: Int)

@Serializable
data class CartCountRequest(val count: Int)

/** 不带金额，以服务端为准。[requestId] 的用法同 [com.carai.app.domain.order.CreateOrderRequest] */
@Serializable
data class CheckoutRequest(val requestId: String, val itemIds: List<String>, val recipient: Recipient, val couponId: String? = null)

/** 购物车存在服务端，换手机还在。每个修改都返回改完后的整个购物车 */
interface CartRepository {
    suspend fun load(): AppResult<Cart>
    /** 已有同规格的就加数量 */
    suspend fun add(request: AddToCartRequest): AppResult<Cart>
    suspend fun setCount(itemId: String, count: Int): AppResult<Cart>
    suspend fun remove(itemIds: List<String>): AppResult<Cart>
    /** 这几件一起结算可用的券，减得最多的在前 */
    suspend fun coupons(itemIds: List<String>): AppResult<List<OrderCoupon>>
    /** 每件商品生成一个订单，要么全部成功要么全部失败；成功后服务端把它们移出购物车 */
    suspend fun checkout(request: CheckoutRequest): AppResult<List<Order>>
}

class RemoteCartRepository(private val http: HttpClient) : CartRepository {
    override suspend fun load() = http.get<ApiEnvelope<Cart>>("/cart").unwrap()
    override suspend fun add(request: AddToCartRequest) = http.post<ApiEnvelope<Cart>>("/cart/items", jsonBody(request)).unwrap()
    override suspend fun setCount(itemId: String, count: Int) = http.put<ApiEnvelope<Cart>>("/cart/items/$itemId", jsonBody(CartCountRequest(count))).unwrap()
    override suspend fun remove(itemIds: List<String>) = http.delete<ApiEnvelope<Cart>>("/cart/items", mapOf("ids" to itemIds.joinToString(","))).unwrap()
    override suspend fun coupons(itemIds: List<String>) = http.get<ApiEnvelope<List<OrderCoupon>>>("/cart/coupons", mapOf("ids" to itemIds.joinToString(","))).unwrap()
    override suspend fun checkout(request: CheckoutRequest) = http.post<ApiEnvelope<List<Order>>>("/cart/checkout", jsonBody(request)).unwrap()
}

/** [items] 为 null 表示没登录或还没加载；[loginId] 是属于哪次登录的 */
data class CartState(val loginId: Long? = null, val items: List<CartItem>? = null) {
    /** 角标上的数字：有几种商品，不是一共几件 */
    val size: Int get() = items?.size ?: 0
}

/**
 * 购物车，全局只有这一份：商品详情、精选首页的角标和购物车页都看它。
 * 修改一个一个地提交，后发的不会被先发的结果盖掉；期间换了账号，旧账号的结果作废。
 */
class CartManager(private val repo: CartRepository, private val session: SessionManager, private val events: EventBus) {
    private val _state = MutableStateFlow(CartState(session.loginId))
    val state: StateFlow<CartState> = _state.asStateFlow()
    private val order = Mutex()

    init { session.addListener { _state.update { s -> if (s.loginId == session.loginId) s else CartState(session.loginId) } } }

    suspend fun refresh(): AppResult<Unit> = sync { repo.load() }

    suspend fun add(product: Product, spec: String, count: Int): AppResult<Unit> =
        checked(count) { sync { repo.add(AddToCartRequest(product.id, spec, count)) } }

    /** [loginId]：用户看着的是哪次登录的购物车，见 [CartState.loginId]。已经不是那次登录就不提交 */
    suspend fun setCount(itemId: String, count: Int, loginId: Long?): AppResult<Unit> = checked(count) { sync(loginId) { repo.setCount(itemId, count) } }

    suspend fun remove(itemIds: List<String>): AppResult<Unit> = sync { repo.remove(itemIds) }

    suspend fun coupons(itemIds: List<String>): AppResult<List<OrderCoupon>> = repo.coupons(itemIds)

    suspend fun checkout(request: CheckoutRequest): AppResult<List<Order>> = exclusive { loginId ->
        repo.checkout(request).onSuccess { write(loginId) { items -> items?.filterNot { it.id in request.itemIds } } }
    }.onSuccess { orders -> orders.forEach { events.post(OrderChanged(it)) } }

    private suspend fun sync(loginId: Long? = session.loginId, call: suspend () -> AppResult<Cart>): AppResult<Unit> =
        exclusive(loginId) { id -> call().onSuccess { cart -> write(id) { cart.items } }.map { } }

    /** 排队或请求期间换了登录就算失败，不能把东西加到别人的购物车里 */
    private suspend fun <T> exclusive(loginId: Long? = session.loginId, block: suspend (loginId: Long) -> AppResult<T>): AppResult<T> {
        if (loginId == null) return AppResult.Failure(AppError.Unauthorized())
        return order.withLock { session.sameLogin(loginId) { block(loginId) } }
    }

    private fun write(loginId: Long, change: (List<CartItem>?) -> List<CartItem>?) = _state.update { if (it.loginId == loginId) it.copy(items = change(it.items)) else it }

    private inline fun checked(count: Int, block: () -> AppResult<Unit>): AppResult<Unit> =
        if (count in 1..CreateOrderUseCase.MAX_COUNT) block() else AppResult.Failure(AppError.Validation(i18n("order_invalid_quantity")))
}
