package com.carai.app.domain.mall

import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.order.CreateOrderRequest
import com.carai.app.domain.order.CreateOrderUseCase
import com.carai.app.domain.order.Order
import com.carai.app.domain.order.OrderCoupon
import com.carai.app.domain.order.OrderRepository
import com.carai.app.domain.order.Recipient

/** 确认订单页上的一行商品 */
data class CheckoutLine(val title: String, val imageUrl: String, val spec: String, val count: Int, val unitCents: Long, val points: Long)

/** 一次下单。直接购买和购物车结算用同一个确认订单页，差别只在这里 */
interface Checkout {
    suspend fun lines(): AppResult<List<CheckoutLine>>
    /** 可用的券，减得最多的在前 */
    suspend fun coupons(): AppResult<List<OrderCoupon>>
    /** [requestId] 不变时重复提交不会重复下单 */
    suspend fun submit(requestId: String, recipient: Recipient, couponId: String?): AppResult<List<Order>>
}

/** 直接购买一件商品 */
internal class BuyNowCheckout(
    private val productId: String,
    private val spec: String,
    private val count: Int,
    private val mall: MallRepository,
    private val orders: OrderRepository,
    private val createOrder: CreateOrderUseCase,
) : Checkout {
    override suspend fun lines() = mall.product(productId).map { listOf(CheckoutLine(it.title, it.imageUrl, spec, count, it.priceCents, it.points ?: 0)) }
    override suspend fun coupons() = orders.coupons(productId, count)
    override suspend fun submit(requestId: String, recipient: Recipient, couponId: String?) =
        createOrder(CreateOrderRequest(requestId, productId, spec, count, recipient, couponId)).map { listOf(it) }
}

/** 结算购物车里的几件 */
internal class CartCheckout(private val itemIds: List<String>, private val cart: CartManager) : Checkout {
    override suspend fun lines(): AppResult<List<CheckoutLine>> {
        // 价格可能变了、也可能刚下架，进来重新取一次
        when (val r = cart.refresh()) { is AppResult.Failure -> return r; is AppResult.Success -> Unit }
        val items = cart.state.value.items.orEmpty().filter { it.id in itemIds && it.available }
        if (items.size != itemIds.size) return AppResult.Failure(AppError.Validation(i18n("mall_cart_changed")))
        return AppResult.Success(items.map { CheckoutLine(it.title, it.imageUrl, it.spec, it.count, it.unitCents, it.points) })
    }

    override suspend fun coupons() = cart.coupons(itemIds)

    override suspend fun submit(requestId: String, recipient: Recipient, couponId: String?): AppResult<List<Order>> {
        val to = recipient.trimmed()
        to.error()?.let { return AppResult.Failure(AppError.Validation(it)) }
        return cart.checkout(CheckoutRequest(requestId, itemIds, to, couponId))
    }
}
