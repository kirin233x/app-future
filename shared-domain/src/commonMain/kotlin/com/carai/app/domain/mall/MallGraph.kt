package com.carai.app.domain.mall

import com.carai.app.domain.benefit.BenefitRepository
import com.carai.app.domain.benefit.CouponSkill
import com.carai.app.domain.benefit.RemoteBenefitRepository
import com.carai.app.domain.common.ModuleContext
import com.carai.app.domain.common.ModuleGraph
import com.carai.app.domain.contract.MessageApi
import com.carai.app.domain.order.AddressRepository
import com.carai.app.domain.order.CancelOrderUseCase
import com.carai.app.domain.order.ConfirmReceiptUseCase
import com.carai.app.domain.order.CreateOrderUseCase
import com.carai.app.domain.order.OrderRepository
import com.carai.app.domain.order.OrderSkill
import com.carai.app.domain.order.RemoteAddressRepository
import com.carai.app.domain.order.RemoteOrderRepository
import com.carai.app.domain.order.SaveAddressUseCase
import kotlinx.coroutines.CoroutineScope

/** 精选：商品、评价、订单、收货地址、优惠券 */
class MallGraph(private val ctx: ModuleContext, private val messageApi: MessageApi) : ModuleGraph() {
    private val core = ctx.core

    init {
        // 商品码只接受商品编号，不能让码里的内容决定任意跳转目标或附带参数。
        core.router.scanSchemes.register("carai-product") { id ->
            if (PRODUCT_ID.matches(id)) "product/$id" else null
        }
    }

    val mallRepository: MallRepository by lazy { RemoteMallRepository(ctx.apiClient, core.cache, core.breakers["mall_home"]) }
    val reviewRepository: ReviewRepository by lazy { RemoteReviewRepository(ctx.apiClient, isBlocked = { it in messageApi.blockedNow }) }
    val orderRepository: OrderRepository by lazy { RemoteOrderRepository(ctx.apiClient) }
    internal val cartRepository: CartRepository by lazy { RemoteCartRepository(ctx.apiClient) }
    /** 购物车，全局只有这一份 */
    val cart: CartManager by lazy { CartManager(cartRepository, ctx.session, core.events) }
    val addressRepository: AddressRepository by lazy { RemoteAddressRepository(ctx.apiClient) }
    val benefitRepository: BenefitRepository by lazy { RemoteBenefitRepository(ctx.apiClient) }

    val toggleProductFavorite get() = ToggleProductFavoriteUseCase(mallRepository, ctx.session, core.events)
    val submitReview get() = SubmitReviewUseCase(reviewRepository, ctx.session, core.events)
    val createOrder get() = CreateOrderUseCase(orderRepository, ctx.session, core.events)
    val confirmReceipt get() = ConfirmReceiptUseCase(orderRepository, ctx.session, core.events)
    val cancelOrder get() = CancelOrderUseCase(orderRepository, ctx.session, core.events)
    /** 直接购买一件 */
    fun buyNow(productId: String, spec: String, count: Int): Checkout = BuyNowCheckout(productId, spec, count, mallRepository, orderRepository, createOrder)
    /** 结算购物车里的这几件 */
    fun checkout(cartItemIds: List<String>): Checkout = CartCheckout(cartItemIds, cart)
    fun cartViewModel(scope: CoroutineScope) = CartViewModel(scope, cart)
    val saveAddress get() = SaveAddressUseCase(addressRepository)

    override val skills get() = listOf(OrderSkill(orderRepository), CouponSkill(benefitRepository, core.clock))
}

private val PRODUCT_ID = Regex("""[A-Za-z0-9_\-]{1,64}""")
