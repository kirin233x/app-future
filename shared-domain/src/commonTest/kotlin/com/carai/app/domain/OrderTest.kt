package com.carai.app.domain

import com.carai.app.domain.AppGraph
import com.carai.app.domain.AppConfig
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.CoreGraph
import com.carai.app.core.json.AppJson
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.mall.CreateReviewRequest
import com.carai.app.domain.order.Address
import com.carai.app.domain.order.CreateOrderRequest
import com.carai.app.domain.order.Order
import com.carai.app.domain.order.OrderStatus
import com.carai.app.domain.order.Recipient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OrderTest {
    private suspend fun graph() = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true)).apply { login("13812345678", MockApi.MOCK_SMS_CODE) }
    private val request = CreateOrderRequest("r1", "p1", "曜石黑", 2, Recipient("李四", "13800000001", "深圳市南山区示例路 2 号"))

    @Test
    fun retryDoesNotCreateSecondOrder() = runTest {
        val g = graph()
        val first = g.mall.createOrder(request).getOrNull()!!
        assertEquals(first.unitCents * 2, first.totalCents)
        assertEquals(first.id, g.mall.createOrder(request).getOrNull()!!.id)
        assertEquals(listOf(first.id), g.mall.orderRepository.list(OrderStatus.UNPAID, null, 20).getOrNull()!!.items.map { it.id })
    }

    @Test
    fun finishedOrderCanBeReviewedOnce() = runTest {
        val g = graph()
        val done = g.mall.orderRepository.list(OrderStatus.DONE, null, 20).getOrNull()!!.items.first()
        val shipped = g.mall.orderRepository.list(OrderStatus.SHIPPED, null, 20).getOrNull()!!.items.first()
        val before = g.mall.mallRepository.product(done.productId).getOrNull()!!
        val review = CreateReviewRequest(5, " 很好用 ", anonymous = true)
        assertIs<AppResult.Failure>(g.mall.submitReview(done, review.copy(rating = 0)))
        assertIs<AppResult.Failure>(g.mall.submitReview(shipped, review))
        assertTrue(g.mall.submitReview(done, review).getOrNull()!!.reviewed)
        // 页面数据过期时由服务端拒绝
        assertIs<AppResult.Failure>(g.mall.submitReview(done, review))
        assertEquals(before.reviewCount + 1, g.mall.mallRepository.product(done.productId).getOrNull()!!.reviewCount)
        val first = g.mall.reviewRepository.reviews(done.productId, null, 20).getOrNull()!!.items.first()
        assertEquals("很好用", first.content)
        assertEquals("", first.author.id)
    }

    @Test
    fun receivedOrderBecomesReviewable() = runTest {
        val g = graph()
        val shipped = g.mall.orderRepository.list(OrderStatus.SHIPPED, null, 20).getOrNull()!!.items.first()
        val events = g.mall.orderRepository.shipping(shipped.id).getOrNull()!!.events
        assertEquals(events.sortedByDescending { it.timeMillis }, events)
        val done = g.mall.confirmReceipt(shipped).getOrNull()!!
        assertTrue(done.reviewable)
        // 重复点击、数据过期都不会再改状态
        assertIs<AppResult.Failure>(g.mall.confirmReceipt(done))
        assertIs<AppResult.Failure>(g.mall.confirmReceipt(shipped))
        val unpaid = g.mall.createOrder(request).getOrNull()!!
        assertIs<AppResult.Failure>(g.mall.orderRepository.shipping(unpaid.id))
    }

    @Test
    fun blockedUsersReviewsAreHidden() = runTest {
        val g = graph()
        suspend fun reviews() = g.mall.reviewRepository.reviews("p3", null, 50).getOrNull()!!.items
        val author = reviews().first { it.author.id.isNotEmpty() }.author
        g.messageApi.block(author)
        assertTrue(reviews().isNotEmpty())
        assertTrue(reviews().none { it.author.id == author.id })
    }

    @Test
    fun invalidRecipientIsRejected() = runTest {
        val g = graph()
        val bad = listOf(request.copy(recipient = Recipient("", "13800000001", "深圳市南山区")), request.copy(recipient = request.recipient.copy(phone = "123")), request.copy(count = 0))
        bad.forEach { assertIs<AppResult.Failure>(g.mall.createOrder(it)) }
        assertTrue(g.mall.orderRepository.list(OrderStatus.UNPAID, null, 20).getOrNull()!!.items.isEmpty())
    }

    @Test
    fun onlyUnpaidOrderCanBeCancelled() = runTest {
        val g = graph()
        val o = g.mall.createOrder(request).getOrNull()!!
        val cancelled = g.mall.cancelOrder(o).getOrNull()!!
        assertEquals(OrderStatus.CANCELLED, cancelled.status)
        assertIs<AppResult.Failure>(g.mall.cancelOrder(cancelled))
        // 页面数据过期时由服务端拒绝
        assertIs<AppResult.Failure>(g.mall.cancelOrder(o))
        assertEquals(OrderStatus.CANCELLED, g.mall.orderRepository.order(o.id).getOrNull()!!.status)
    }

    @Test
    fun couponIsSpentOnceAndReturnedOnCancel() = runTest {
        val g = graph()
        val request = request.copy(count = 4)
        // 两件没到这张券的门槛
        assertFalse(g.mall.orderRepository.coupons("p1", 2).getOrNull()!!.any { it.coupon.id == "c1" })
        suspend fun ids() = g.mall.orderRepository.coupons("p1", 4).getOrNull()!!.map { it.coupon.id }
        val best = g.mall.orderRepository.coupons("p1", 4).getOrNull()!!.first()
        assertEquals("c1", best.coupon.id)
        val o = g.mall.createOrder(request.copy(couponId = "c1")).getOrNull()!!
        assertEquals(o.unitCents * 4 - best.discountCents, o.totalCents)
        assertFalse("c1" in ids())
        assertEquals(2, g.user.userRepository.assets().getOrNull()!!.coupons)
        // 同一张券不能再下一单；重试同一个请求仍返回原订单
        assertIs<AppResult.Failure>(g.mall.createOrder(request.copy(requestId = "r2", couponId = "c1")))
        assertEquals(o.id, g.mall.createOrder(request.copy(couponId = "c1")).getOrNull()!!.id)
        g.mall.cancelOrder(o)
        assertTrue("c1" in ids())
    }

    @Test
    fun onlyOneDefaultAddress() = runTest {
        val g = graph()
        assertIs<AppResult.Failure>(g.mall.saveAddress(Address(recipient = Recipient("李四"))))
        val added = g.mall.saveAddress(Address(recipient = request.recipient, isDefault = true)).getOrNull()!!
        val list = g.mall.addressRepository.list().getOrNull()!!
        assertEquals(added.id, list.first().id)
        assertEquals(1, list.count { it.isDefault })
        // 删掉默认地址后，剩下的顶上
        g.mall.addressRepository.delete(added.id)
        assertTrue(g.mall.addressRepository.list().getOrNull()!!.single().isDefault)
    }

    @Test
    fun assistantFindsLatestOrder() = runTest {
        val g = graph()
        val o = g.mall.createOrder(request).getOrNull()!!
        val f = g.assistant.matchExample("我的订单到哪了？")!!
        val reply = f.execute(FunctionCall(f.name))
        assertTrue(o.title in reply.text && "待付款" in reply.text, reply.text)
    }

    /** 「待付款的订单」只答待付款的；「取消订单」不是在查订单 */
    @Test
    fun assistantListsOrdersByStatus() = runTest {
        val g = graph()
        suspend fun ask(text: String): String {
            val call = assertIs<LocalPlan.Run>(g.assistantUnderstanding.understand(text), text).calls.single()
            assertEquals("order_latest", call.name, text)
            return g.assistant[call.name]!!.execute(call).text
        }
        assertEquals("没有待付款的订单", ask("待付款的订单"))
        val o = g.mall.createOrder(request).getOrNull()!!
        listOf("待付款的订单", "我有没有没付款的订单", "还有几个未支付的订单").forEach { assertEquals("待付款的订单有 1 个：「${o.title}」× ${o.count}", ask(it), it) }
        assertTrue(ask("待收货的订单有哪些").startsWith("待收货的订单有 1 个"))
        assertTrue(ask("我的订单到哪了").startsWith("最近一笔订单"))
        listOf("取消订单", "取消我的订单", "打开待付款订单").forEach {
            assertTrue((g.assistantUnderstanding.understand(it) as? LocalPlan.Run)?.calls.orEmpty().none { c -> c.name == "order_latest" }, it)
        }
    }

    @Test
    fun unknownStatusDoesNotBreakParsing() {
        val o = AppJson.decodeFromString(Order.serializer(), """{"id":"1","productId":"p","title":"t","imageUrl":"","unitCents":1,"totalCents":1,"status":"refunding"}""")
        assertEquals(OrderStatus.UNKNOWN, o.status)
    }

    @Test
    fun assistantReportsShipping() = runTest {
        val g = graph()
        val f = g.assistant["order_shipping"]!!
        val card = assertIs<AssistantReply.Card>(f.execute(FunctionCall(f.name)))
        assertTrue("派送" in card.text, card.text)
        val events = g.mall.orderRepository.shipping(g.mall.orderRepository.list(OrderStatus.SHIPPED, null, 1).getOrNull()!!.items.first().id).getOrNull()!!.events
        val shown = card.data["events"]!!.jsonArray.map { it.jsonObject["text"]!!.jsonPrimitive.content }
        assertEquals(events.take(4).map { it.text }, shown, "新的在前")
        g.mall.confirmReceipt(g.mall.orderRepository.list(OrderStatus.SHIPPED, null, 1).getOrNull()!!.items.first())
        assertEquals("没有正在配送的订单", f.execute(FunctionCall(f.name)).text)
    }

    /** 只说第一单会让人以为只有这一单在路上 */
    @Test
    fun assistantMentionsOtherShippingOrders() = runTest {
        fun order(id: String) = """{"id":"$id","productId":"p","title":"商品$id","imageUrl":"","unitCents":1,"totalCents":1,"status":"shipped"}"""
        suspend fun ask(orders: List<String>, events: String): AssistantReply {
            val engine = MockHttpEngine()
                .on(HttpMethod.GET, "/shipping") { MockHttpEngine.json(200, """{"code":0,"data":{"company":"c","trackingNo":"SF123","events":$events}}""") }
                .on(HttpMethod.GET, "/orders") { MockHttpEngine.json(200, """{"code":0,"data":{"items":${orders.map(::order)}}}""") }
            val f = AppGraph(CoreGraph.forTest(httpEngine = engine), AppConfig(useMockApi = false)).assistant["order_shipping"]!!
            return f.execute(FunctionCall(f.name))
        }
        val two = assertIs<AssistantReply.Card>(ask(listOf("1", "2"), """[{"text":"派送中","timeMillis":2},{"text":"已发货","timeMillis":1}]"""))
        assertTrue("商品1" in two.text && "还有别的订单" in two.text, two.text)
        assertFalse("SF123" in two.data.toString(), "运单号不能进卡片数据，云端看得到")
        val one = assertIs<AssistantReply.Text>(ask(listOf("1"), "[]"))
        assertTrue("还没有物流动态" in one.text && "还有别的" !in one.text, one.text)
    }
}
