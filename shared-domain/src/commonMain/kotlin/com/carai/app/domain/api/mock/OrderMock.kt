package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.mall.Product
import com.carai.app.domain.order.CreateOrderRequest
import com.carai.app.domain.benefit.Coupon
import com.carai.app.domain.benefit.CouponStatus
import com.carai.app.domain.order.Order
import com.carai.app.domain.order.OrderCoupon
import com.carai.app.domain.order.OrderStatus
import com.carai.app.domain.order.Recipient
import com.carai.app.domain.order.Shipping
import com.carai.app.domain.order.ShippingEvent

/** 购物车结算也要用的下单逻辑 */
internal class MockOrders(
    val usable: (Product, count: Int) -> List<OrderCoupon>,
    val byRequest: (requestId: String) -> Order?,
    val place: (requestId: String, Product, spec: String, count: Int, Recipient, OrderCoupon?) -> Order,
)

/** 订单：不含支付 */
internal fun MockHttpEngine.installOrder(clock: AppClock, products: List<Product>, coupons: MutableList<Coupon>, reviews: MockReviews): MockOrders {
    fun order(id: String, p: Product, spec: String, count: Int, status: OrderStatus, to: Recipient, time: Long) = Order(
        id, p.id, p.title, p.imageUrl, spec, count, p.priceCents, p.priceCents * count, (p.points ?: 0) * count, status, to, time,
    )
    val sample = Recipient("张三", "13800000000", "广东省深圳市南山区示例路 1 号")
    val now = clock.nowMillis()
    val orders = listOf(OrderStatus.SHIPPED, OrderStatus.DONE, OrderStatus.CANCELLED).mapIndexed { i, s ->
        val p = products[i * 3]
        order("2026000$i", p, p.specs.first(), i + 1, s, sample, now - (i + 1) * 5 * 86_400_000L)
    }.toMutableList()
    installReview(reviews, products, orders)
    val byRequest = HashMap<String, String>()
    /** 订单号 → 用掉的券 */
    val usedCoupons = HashMap<String, String>()
    fun usable(p: Product, count: Int): List<OrderCoupon> {
        val total = p.priceCents * count
        return coupons.filter { c -> c.status == CouponStatus.USABLE && total >= c.minSpendCents && (c.id == "c2" || c.id == "c1" && p.id == "p1") }
            .map { OrderCoupon(it, minOf(it.amountCents, total)) }.sortedByDescending { it.discountCents }
    }
    fun mark(couponId: String, status: CouponStatus) { coupons.indexOfFirst { it.id == couponId }.let { if (it >= 0) coupons[it] = coupons[it].copy(status = status) } }
    fun placed(requestId: String) = byRequest[requestId]?.let { id -> orders.first { it.id == id } }
    fun place(requestId: String, p: Product, spec: String, count: Int, to: Recipient, coupon: OrderCoupon?): Order {
        val full = order("2026100${orders.size}", p, spec, count, OrderStatus.UNPAID, to, clock.nowMillis())
        val o = coupon?.let { full.copy(discountCents = it.discountCents, totalCents = full.totalCents - it.discountCents) } ?: full
        coupon?.let { usedCoupons[o.id] = it.coupon.id; mark(it.coupon.id, CouponStatus.USED) }
        byRequest[requestId] = o.id
        orders.add(0, o)
        return o
    }

    route(HttpMethod.GET, "/orders/coupons") { req ->
        req.authed { products.firstOrNull { it.id == req.query("productId") }?.let { ok(usable(it, req.query("count")?.toIntOrNull() ?: 1)) } ?: fail(40401, "商品已下架") }
    }

    route(HttpMethod.GET, "/orders") { req ->
        req.authed { ok(orders.filter { o -> req.query("status")?.let { it == o.status.id } ?: true }.pageOf(req)) }
    }
    route(HttpMethod.POST, "/orders") { req ->
        req.authed {
            val r = req.body<CreateOrderRequest>()
            val existing = placed(r.requestId)
            val product = products.firstOrNull { it.id == r.productId }
            val coupon = r.couponId?.let { id -> product?.let { p -> usable(p, r.count).firstOrNull { it.coupon.id == id } } }
            when {
                existing != null -> ok(existing)
                product == null -> fail(40401, "商品已下架")
                r.couponId != null && coupon == null -> fail(40902, "优惠券已失效，请重新选择")
                else -> ok(place(r.requestId, product, r.spec, r.count, r.recipient, coupon))
            }
        }
    }
    route(HttpMethod.GET, "/orders/{id}") { req -> req.authed { orders.firstOrNull { it.id == req.path("id") }?.let { ok(it) } ?: fail(40401, "订单不存在") } }
    route(HttpMethod.POST, "/orders/{id}/cancel") { req ->
        req.authed {
            val i = orders.indexOfFirst { it.id == req.path("id") }
            when {
                i < 0 -> fail(40401, "订单不存在")
                orders[i].status != OrderStatus.UNPAID -> fail(40901, "订单状态已变化，请刷新")
                else -> { orders[i] = orders[i].copy(status = OrderStatus.CANCELLED); usedCoupons.remove(orders[i].id)?.let { mark(it, CouponStatus.USABLE) }; ok(orders[i]) }
            }
        }
    }
    route(HttpMethod.POST, "/orders/{id}/confirm") { req ->
        req.authed {
            val i = orders.indexOfFirst { it.id == req.path("id") }
            when {
                i < 0 -> fail(40401, "订单不存在")
                orders[i].status != OrderStatus.SHIPPED -> fail(40901, "订单状态已变化，请刷新")
                else -> { orders[i] = orders[i].copy(status = OrderStatus.DONE); ok(orders[i]) }
            }
        }
    }
    route(HttpMethod.GET, "/orders/{id}/shipping") { req ->
        req.authed {
            val o = orders.firstOrNull { it.id == req.path("id") }
            if (o?.shipped != true) fail(40401, "还没有物流信息") else {
                val texts = listOf("商家已发货，等待揽收", "快件已揽收", "快件到达【深圳转运中心】", "快件正在派送，请保持电话畅通") + if (o.status == OrderStatus.DONE) listOf("已签收，感谢使用") else emptyList()
                ok(Shipping("示例快递", "SF${o.id}0001", texts.mapIndexed { i, t -> ShippingEvent(t, o.createdAtMillis + (i + 1) * 9 * 3_600_000L) }.reversed()))
            }
        }
    }
    return MockOrders(::usable, ::placed, ::place)
}
