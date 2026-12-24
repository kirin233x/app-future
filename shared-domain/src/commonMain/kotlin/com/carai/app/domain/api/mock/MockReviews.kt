package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.community.Author
import com.carai.app.domain.mall.CreateReviewRequest
import com.carai.app.domain.mall.Product
import com.carai.app.domain.mall.Review
import com.carai.app.domain.order.Order
import com.carai.app.domain.order.OrderStatus

/** 商品评价：商品详情要显示数量和平均分，订单要改「已评价」，所以由两边共用 */
internal class MockReviews(private val clock: AppClock) {
    private val now = clock.nowMillis()
    private val byProduct = HashMap<String, List<Review>>()

    fun of(p: Product): List<Review> = byProduct.getOrPut(p.id) {
        // 每 5 个商品留一个没有评价的，用来看空态
        val index = p.id.drop(1).toInt()
        List(if (index % 5 == 4) 0 else 3 + index % 20) { i ->
            Review(
                "${p.id}-r$i", if (i % 4 == 2) Author("", "匿名用户") else Author("c${i % 9}", "车主${2001 + i % 9}"), rating = listOf(5, 5, 4, 5, 3)[i % 5],
                content = listOf("安装很简单，和车内颜色很搭", "做工不错，物流也快", "用了两周，没有异响", "", "包装有点简陋，东西没问题")[i % 5],
                images = if (i % 3 == 0) List(1 + i % 4) { n -> "https://picsum.photos/seed/review${p.id}-$i-$n/600/600" } else emptyList(),
                spec = p.specs[i % p.specs.size], createdAtMillis = now - (i + 1) * 20 * 3_600_000L,
            )
        }
    }

    fun summarize(p: Product): Product = of(p).let { r -> p.copy(reviewCount = r.size, rating = if (r.isEmpty()) 0f else r.sumOf { it.rating } / r.size.toFloat()) }

    fun add(p: Product, order: Order, r: CreateReviewRequest) {
        byProduct[p.id] = listOf(Review("${order.id}-r", if (r.anonymous) Author("", "匿名用户") else Author("me", "我"), r.rating, r.content, r.images, order.spec, clock.nowMillis(), mine = true)) + of(p)
    }
}

/** [orders] 与订单接口共用 */
internal fun MockHttpEngine.installReview(reviews: MockReviews, products: List<Product>, orders: MutableList<Order>) {
    route(HttpMethod.GET, "/products/{id}/reviews") { req -> products.firstOrNull { it.id == req.path("id") }?.let { ok(reviews.of(it).pageOf(req)) } ?: fail(40401, "商品已下架") }
    route(HttpMethod.POST, "/orders/{id}/review") { req ->
        req.authed {
            val i = orders.indexOfFirst { it.id == req.path("id") }
            when {
                i < 0 -> fail(40401, "订单不存在")
                orders[i].status != OrderStatus.DONE -> fail(40901, "订单完成后才能评价")
                orders[i].reviewed -> fail(40903, "这个订单已经评价过了")
                else -> {
                    val o = orders[i].copy(reviewed = true)
                    orders[i] = o
                    reviews.add(products.first { it.id == o.productId }, o, req.body<CreateReviewRequest>())
                    ok(o)
                }
            }
        }
    }
}
