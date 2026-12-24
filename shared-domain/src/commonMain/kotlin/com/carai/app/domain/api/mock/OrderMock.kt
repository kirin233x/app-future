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
import com.carai.app.domain.order.Order
import com.carai.app.domain.order.OrderStatus
import com.carai.app.domain.order.Recipient

/** 订单：不含支付 */
internal fun MockHttpEngine.installOrder(clock: AppClock, products: List<Product>) {
    fun order(id: String, p: Product, spec: String, count: Int, status: OrderStatus, to: Recipient, time: Long) = Order(
        id, p.id, p.title, p.imageUrl, spec, count, p.priceCents, p.priceCents * count, (p.points ?: 0) * count, status, to, time,
    )
    val sample = Recipient("张三", "13800000000", "广东省深圳市南山区示例路 1 号")
    val now = clock.nowMillis()
    val orders = listOf(OrderStatus.SHIPPED, OrderStatus.DONE, OrderStatus.CANCELLED).mapIndexed { i, s ->
        val p = products[i * 3]
        order("2026000$i", p, p.specs.first(), i + 1, s, sample, now - (i + 1) * 5 * 86_400_000L)
    }.toMutableList()
    val byRequest = HashMap<String, String>()

    route(HttpMethod.GET, "/orders") { req ->
        req.authed { ok(orders.filter { o -> req.query("status")?.let { it == o.status.id } ?: true }.pageOf(req)) }
    }
    route(HttpMethod.POST, "/orders") { req ->
        req.authed {
            val r = req.body<CreateOrderRequest>()
            val existing = byRequest[r.requestId]?.let { id -> orders.first { it.id == id } }
            val product = products.firstOrNull { it.id == r.productId }
            when {
                existing != null -> ok(existing)
                product == null -> fail(40401, "商品已下架")
                else -> {
                    val o = order("2026100${orders.size}", product, r.spec, r.count, OrderStatus.UNPAID, r.recipient, clock.nowMillis())
                    byRequest[r.requestId] = o.id
                    orders.add(0, o)
                    ok(o)
                }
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
                else -> { orders[i] = orders[i].copy(status = OrderStatus.CANCELLED); ok(orders[i]) }
            }
        }
    }
}
