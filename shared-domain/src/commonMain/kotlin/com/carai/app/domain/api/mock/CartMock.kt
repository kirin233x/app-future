package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.mall.AddToCartRequest
import com.carai.app.domain.mall.Cart
import com.carai.app.domain.mall.CartCountRequest
import com.carai.app.domain.mall.CartItem
import com.carai.app.domain.mall.CheckoutRequest
import com.carai.app.domain.mall.Product
import com.carai.app.domain.order.OrderCoupon

/** 购物车：默认放两件，其中一件已下架 */
internal fun MockHttpEngine.installCart(products: List<Product>, orders: MockOrders) {
    class Line(val id: String, val product: Product, val spec: String, var count: Int, val available: Boolean = true)
    var next = 0
    val lines = mutableListOf(Line("cart${next++}", products[2], products[2].specs.first(), 1), Line("cart${next++}", products[7], products[7].specs.first(), 1, available = false))
    fun cart() = Cart(lines.map { CartItem(it.id, it.product.id, it.product.title, it.product.imageUrl, it.spec, it.count, it.product.priceCents, it.product.points ?: 0, it.available) })
    fun pick(ids: List<String>) = lines.filter { it.id in ids && it.available }
    /** 每张券用在减得最多的那一件上 */
    fun coupons(chosen: List<Line>): Map<Line, List<OrderCoupon>> = chosen.flatMap { l -> orders.usable(l.product, l.count).map { l to it } }
        .groupBy { it.second.coupon.id }.values.map { same -> same.maxBy { it.second.discountCents } }.groupBy({ it.first }, { it.second })

    val done = HashSet<String>()
    route(HttpMethod.GET, "/cart/coupons") { req ->
        req.authed { ok(coupons(pick(req.query("ids").orEmpty().split(","))).values.flatten().sortedByDescending { it.discountCents }) }
    }
    route(HttpMethod.POST, "/cart/checkout") { req ->
        req.authed {
            val r = req.body<CheckoutRequest>()
            val chosen = pick(r.itemIds)
            val coupon = r.couponId?.let { id -> coupons(chosen).entries.firstNotNullOfOrNull { (l, list) -> list.firstOrNull { it.coupon.id == id }?.let { l to it } } }
            when {
                r.requestId in done -> ok(r.itemIds.mapNotNull { orders.byRequest("${r.requestId}-$it") })
                chosen.size != r.itemIds.size -> fail(40902, "部分商品已下架或已不在购物车里")
                r.couponId != null && coupon == null -> fail(40902, "优惠券已失效，请重新选择")
                else -> {
                    val placed = chosen.map { l -> orders.place("${r.requestId}-${l.id}", l.product, l.spec, l.count, r.recipient, coupon?.takeIf { it.first === l }?.second) }
                    lines -= chosen.toSet()
                    done += r.requestId
                    ok(placed)
                }
            }
        }
    }
    route(HttpMethod.GET, "/cart") { req -> req.authed { ok(cart()) } }
    route(HttpMethod.POST, "/cart/items") { req ->
        req.authed {
            val r = req.body<AddToCartRequest>()
            val product = products.firstOrNull { it.id == r.productId }
            if (product == null) fail(40401, "商品已下架") else {
                val same = lines.firstOrNull { it.product.id == r.productId && it.spec == r.spec && it.available }
                if (same != null) same.count = (same.count + r.count).coerceAtMost(99) else lines.add(0, Line("cart${next++}", product, r.spec, r.count))
                ok(cart())
            }
        }
    }
    route(HttpMethod.PUT, "/cart/items/{id}") { req ->
        req.authed {
            val line = lines.firstOrNull { it.id == req.path("id") }
            if (line == null) fail(40401, "商品已不在购物车里") else { line.count = req.body<CartCountRequest>().count; ok(cart()) }
        }
    }
    route(HttpMethod.DELETE, "/cart/items") { req ->
        req.authed { val ids = req.query("ids").orEmpty().split(","); lines.removeAll { it.id in ids }; ok(cart()) }
    }
}
