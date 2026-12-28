package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.SystemClock
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.order.OrderStatus
import com.carai.app.domain.order.Recipient
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CartTest {
    private var offline = false
    /** 不为空时，修改购物车的请求停在这里 */
    private var gate: CompletableDeferred<Unit>? = null
    private val requests = mutableListOf<HttpRequest>()
    private val mock = MockApi.install(MockHttpEngine(), SystemClock)
    private val graph = AppGraph(
        CoreGraph.forTest(httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest) = if (offline) MockHttpEngine.networkError() else {
                requests += request
                if (request.method == HttpMethod.PUT || request.method == HttpMethod.POST && "/cart" in request.url) gate?.await()
                mock.execute(request)
            }
        }),
        AppConfig(useMockApi = false),
    )
    private val cart get() = graph.mall.cart
    private val items get() = cart.state.value.items.orEmpty()
    private val to = Recipient("李四", "13800000001", "深圳市南山区示例路 2 号")

    private fun test(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) {
        graph.login("13812345678", MockApi.MOCK_SMS_CODE)
        block()
    }
    private suspend fun product(id: String) = graph.mall.mallRepository.product(id).getOrNull()!!

    @Test
    fun sameSpecIsMergedIntoOneLine() = test {
        val p = product("p1")
        val before = run { cart.refresh(); cart.state.value.size }
        cart.add(p, "曜石黑", 1)
        cart.add(p, "曜石黑", 2)
        cart.add(p, "冰川白", 1)
        assertEquals(before + 2, cart.state.value.size)
        assertEquals(3, items.first { it.productId == "p1" && it.spec == "曜石黑" }.count)
        assertIs<AppResult.Failure>(cart.add(p, "曜石黑", 100))
        cart.remove(items.filter { it.spec == "冰川白" }.map { it.id })
        assertEquals(before + 1, items.size)
        assertEquals(items, graph.mall.cartRepository.load().getOrNull()!!.items, "和服务端一致")
    }

    @Test
    fun unavailableItemsAreNeverSelected() = test {
        val vm = graph.mall.cartViewModel(backgroundScope)
        val s = vm.state.value
        val gone = s.items!!.single { !it.available }
        assertTrue(gone.id !in s.selected && s.allSelected)
        vm.toggleAll()
        assertTrue(vm.state.value.selected.isEmpty())
        assertFalse(vm.state.value.canCheckout)
        vm.toggleAll()
        assertEquals(s.selected, vm.state.value.selected)
        cart.add(product("p1"), "曜石黑", 2)
        assertTrue(items.first().id in vm.state.value.selected, "新加的默认选中")
        assertEquals(vm.state.value.items!!.filter { it.available }.sumOf { it.unitCents * it.count }, vm.state.value.totalCents)
    }

    /** 连点几下只提交第一次和最后一次，存完之前不能结算 */
    @Test
    fun rapidCountChangesKeepTheLastOne() = test {
        val vm = graph.mall.cartViewModel(backgroundScope)
        val id = vm.state.value.items!!.first { it.available }.id
        val g = CompletableDeferred<Unit>().also { gate = it }
        launch { vm.setCount(id, 2) }
        vm.setCount(id, 3)
        vm.setCount(id, 4)
        assertEquals(4, vm.state.value.items!!.first { it.id == id }.count, "界面立即变")
        assertFalse(vm.state.value.canCheckout)
        g.complete(Unit)
        assertEquals(4, items.first { it.id == id }.count)
        assertTrue(vm.state.value.canCheckout)
        assertEquals(2, requests.count { it.method == HttpMethod.PUT })
    }

    @Test
    fun failedCountChangeGoesBack() = test {
        val vm = graph.mall.cartViewModel(backgroundScope)
        val item = vm.state.value.items!!.first { it.available }
        offline = true
        assertIs<AppResult.Failure>(vm.setCount(item.id, 9))
        assertEquals(item.count, vm.state.value.items!!.first { it.id == item.id }.count)
    }

    @Test
    fun failsThenRetries() = test {
        offline = true
        val vm = graph.mall.cartViewModel(backgroundScope)
        advanceTimeBy(5_000)
        assertNotNull(vm.state.value.error)
        assertNull(vm.state.value.items)
        offline = false
        vm.load()
        assertNull(vm.state.value.error)
        assertNotNull(vm.state.value.items)
    }

    @Test
    fun checkoutPlacesOneOrderPerItemAndClearsThem() = test {
        cart.add(product("p1"), "曜石黑", 2)
        val ids = items.filter { it.available }.map { it.id }
        assertEquals(2, ids.size)
        val checkout = graph.mall.checkout(ids)
        val lines = checkout.lines().getOrNull()!!
        val coupon = checkout.coupons().getOrNull()!!.first()
        assertIs<AppResult.Failure>(checkout.submit("c1", to.copy(phone = "1"), null))
        val orders = checkout.submit("c1", to, coupon.coupon.id).getOrNull()!!
        assertEquals(2, orders.size)
        assertEquals(lines.sumOf { it.unitCents * it.count } - coupon.discountCents, orders.sumOf { it.totalCents }, "一张券只减一次")
        assertTrue(items.none { it.id in ids }, "买了的不再留在购物车")
        assertTrue(items.isNotEmpty(), "没买的还在")
        // 超时后再点一次
        assertEquals(orders.map { it.id }, checkout.submit("c1", to, coupon.coupon.id).getOrNull()!!.map { it.id })
        assertEquals(2, graph.mall.orderRepository.list(OrderStatus.UNPAID, null, 20).getOrNull()!!.items.size)
        assertNotNull(checkout.lines().errorOrNull(), "已经不在购物车里的不能再结算")
    }

    @Test
    fun cartBelongsToTheAccount() = test {
        cart.refresh()
        assertTrue(items.isNotEmpty())
        val g = CompletableDeferred<Unit>().also { gate = it }
        val p = product("p1")
        val old = launch { cart.add(p, "曜石黑", 1) }
        var queued: AppResult<Unit>? = null
        launch { queued = cart.add(p, "冰川白", 1) }
        graph.sessionManager.login(Session("other", user = User("u2", "别人", "13900000000")))
        assertNull(cart.state.value.items, "换了账号要重新加载")
        g.complete(Unit)
        old.join()
        assertNull(cart.state.value.items, "旧账号的结果不能写进来")
        assertIs<AppResult.Failure>(queued, "排着队的不能加到新账号里")
        graph.logout()
        assertIs<AppResult.Failure>(cart.add(p, "曜石黑", 1))
    }

    /** 连着点加号，第一次还没返回就换了账号：后面的数量不能再提交，更不能用新账号的身份提交 */
    @Test
    fun switchingAccountStopsTheRemainingCountChanges() = test {
        val vm = graph.mall.cartViewModel(backgroundScope)
        val id = vm.state.value.items!!.first { it.available }.id
        val g = CompletableDeferred<Unit>().also { gate = it }
        var result: AppResult<Unit>? = null
        launch { result = vm.setCount(id, 2) }
        vm.setCount(id, 3)
        graph.sessionManager.login(Session("other", user = User("u2", "别人", "13900000000")))
        g.complete(Unit)
        assertIs<AppError.Unauthorized>(result?.errorOrNull())
        assertEquals(listOf("""{"count":2}"""), requests.filter { it.method == HttpMethod.PUT }.map { it.body!!.decodeToString() })
        assertFalse(vm.state.value.saving, "不能一直停在保存中")
        assertNull(cart.state.value.items)
    }

    /** 结算成功的结果回来时已经是别人登录：不通知，否则新账号的页面会收到旧账号的订单 */
    @Test
    fun checkoutResultIsNotAnnouncedToAnotherAccount() = test {
        cart.refresh()
        val events = mutableListOf<Any>()
        backgroundScope.launch { graph.core.events.all.collect { events += it } }
        val checkout = graph.mall.checkout(items.filter { it.available }.map { it.id })
        val g = CompletableDeferred<Unit>().also { gate = it }
        var result: AppResult<*>? = null
        launch { result = checkout.submit("c1", to, null) }
        graph.sessionManager.login(Session("other", user = User("u2", "别人", "13900000000")))
        g.complete(Unit)
        assertIs<AppError.Unauthorized>(result?.errorOrNull())
        assertEquals(emptyList(), events)
    }
}
