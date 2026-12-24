package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.json.AppJson
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.order.Address
import com.carai.app.domain.order.CreateOrderRequest
import com.carai.app.domain.order.Order
import com.carai.app.domain.order.OrderStatus
import com.carai.app.domain.order.Recipient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OrderTest {
    private suspend fun graph() = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true)).apply { login("13812345678", MockApi.MOCK_SMS_CODE) }
    private val request = CreateOrderRequest("r1", "p1", "曜石黑", 2, Recipient("李四", "13800000001", "深圳市南山区示例路 2 号"))

    @Test
    fun retryDoesNotCreateSecondOrder() = runTest {
        val g = graph()
        val first = g.createOrder(request).getOrNull()!!
        assertEquals(first.unitCents * 2, first.totalCents)
        assertEquals(first.id, g.createOrder(request).getOrNull()!!.id)
        assertEquals(listOf(first.id), g.orderRepository.list(OrderStatus.UNPAID, null, 20).getOrNull()!!.items.map { it.id })
    }

    @Test
    fun invalidRecipientIsRejected() = runTest {
        val g = graph()
        val bad = listOf(request.copy(recipient = Recipient("", "13800000001", "深圳市南山区")), request.copy(recipient = request.recipient.copy(phone = "123")), request.copy(count = 0))
        bad.forEach { assertIs<AppResult.Failure>(g.createOrder(it)) }
        assertTrue(g.orderRepository.list(OrderStatus.UNPAID, null, 20).getOrNull()!!.items.isEmpty())
    }

    @Test
    fun onlyUnpaidOrderCanBeCancelled() = runTest {
        val g = graph()
        val o = g.createOrder(request).getOrNull()!!
        val cancelled = g.cancelOrder(o).getOrNull()!!
        assertEquals(OrderStatus.CANCELLED, cancelled.status)
        assertIs<AppResult.Failure>(g.cancelOrder(cancelled))
        // 页面数据过期时由服务端拒绝
        assertIs<AppResult.Failure>(g.cancelOrder(o))
        assertEquals(OrderStatus.CANCELLED, g.orderRepository.order(o.id).getOrNull()!!.status)
    }

    @Test
    fun onlyOneDefaultAddress() = runTest {
        val g = graph()
        assertIs<AppResult.Failure>(g.saveAddress(Address(recipient = Recipient("李四"))))
        val added = g.saveAddress(Address(recipient = request.recipient, isDefault = true)).getOrNull()!!
        val list = g.addressRepository.list().getOrNull()!!
        assertEquals(added.id, list.first().id)
        assertEquals(1, list.count { it.isDefault })
        // 删掉默认地址后，剩下的顶上
        g.addressRepository.delete(added.id)
        assertTrue(g.addressRepository.list().getOrNull()!!.single().isDefault)
    }

    @Test
    fun assistantFindsLatestOrder() = runTest {
        val g = graph()
        val o = g.createOrder(request).getOrNull()!!
        val f = g.assistant.matchExample("我的订单到哪了？")!!
        val reply = f.execute(FunctionCall(f.name))
        assertTrue(o.title in reply.text && "待付款" in reply.text, reply.text)
    }

    @Test
    fun unknownStatusDoesNotBreakParsing() {
        val o = AppJson.decodeFromString(Order.serializer(), """{"id":"1","productId":"p","title":"t","imageUrl":"","unitCents":1,"totalCents":1,"status":"refunding"}""")
        assertEquals(OrderStatus.UNKNOWN, o.status)
    }
}
