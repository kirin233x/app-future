package com.carai.app.domain.order

import com.carai.app.core.event.EventBus
import com.carai.app.core.i18n.tr
import com.carai.app.core.json.SafeEnumSerializer
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import com.carai.app.core.util.Validators
import com.carai.app.domain.common.PageDto
import com.carai.app.domain.benefit.Coupon
import kotlinx.serialization.Serializable

/** [id] 是接口取值；服务端新增的状态按 [UNKNOWN] 显示，不影响整个列表 */
enum class OrderStatus(val id: String, internal val zh: String, private val en: String) {
    UNPAID("unpaid", "待付款", "To pay"), PAID("paid", "待发货", "To ship"), SHIPPED("shipped", "待收货", "To receive"), DONE("done", "已完成", "Completed"), CANCELLED("cancelled", "已取消", "Cancelled"),
    UNKNOWN("", "处理中", "Processing");

    val title: String get() = tr(zh, en)


    object Safe : SafeEnumSerializer<OrderStatus>("OrderStatus", entries, UNKNOWN, { it.id })
}

@Serializable
data class Recipient(val name: String = "", val phone: String = "", val address: String = "") {
    internal fun trimmed() = Recipient(name.trim(), phone.trim(), address.trim())

    /** 填写有误时的提示，正确时为 null */
    internal fun error(): String? = when {
        name.isEmpty() -> tr("请填写收货人", "Enter the recipient's name")
        !Validators.isMobile(phone) -> tr("请填写正确的手机号", "Enter a valid phone number")
        address.length < 5 -> tr("请填写详细地址", "Enter the full address")
        else -> null
    }
}

/** 金额单位：分，都由服务端计算 */
@Serializable
data class Order(
    val id: String, val productId: String, val title: String, val imageUrl: String, val spec: String = "", val count: Int = 1,
    val unitCents: Long, val totalCents: Long, val totalPoints: Long = 0,
    @Serializable(with = OrderStatus.Safe::class) val status: OrderStatus = OrderStatus.UNKNOWN,
    val recipient: Recipient = Recipient(), val createdAtMillis: Long = 0,
    /** 优惠券减免；[totalCents] 是减免之后的 */
    val discountCents: Long = 0,
    val reviewed: Boolean = false,
) {
    val shipped: Boolean get() = status == OrderStatus.SHIPPED || status == OrderStatus.DONE
    val reviewable: Boolean get() = status == OrderStatus.DONE && !reviewed
}

/** 一条物流动态 */
@Serializable
data class ShippingEvent(val text: String, val timeMillis: Long)

/** 物流信息，[events] 新的在前；刚发货时可能还没有动态 */
@Serializable
data class Shipping(val company: String, val trackingNo: String, val events: List<ShippingEvent> = emptyList())

/** 本单可用的券，[discountCents] 是能减多少 */
@Serializable
data class OrderCoupon(val coupon: Coupon, val discountCents: Long)

/** 不带金额：价格以服务端为准。[requestId] 一次下单固定不变，超时重试时服务端据此去重 */
@Serializable
data class CreateOrderRequest(val requestId: String, val productId: String, val spec: String, val count: Int, val recipient: Recipient, val couponId: String? = null)

/** 订单新建或状态变化，列表和详情据此更新 */
data class OrderChanged(val order: Order)

interface OrderRepository {
    suspend fun create(request: CreateOrderRequest): AppResult<Order>
    /** 本单可用的优惠券，减得最多的在前；能不能用、减多少都由服务端判断 */
    suspend fun coupons(productId: String, count: Int): AppResult<List<OrderCoupon>>
    /** [status] 为 null 时查全部 */
    suspend fun list(status: OrderStatus?, cursor: String?, size: Int): AppResult<Page<Order>>
    suspend fun order(id: String): AppResult<Order>
    suspend fun cancel(id: String): AppResult<Order>
    suspend fun confirmReceipt(id: String): AppResult<Order>
    suspend fun shipping(id: String): AppResult<Shipping>
}

class RemoteOrderRepository(private val http: HttpClient) : OrderRepository {
    override suspend fun create(request: CreateOrderRequest) = http.post<ApiEnvelope<Order>>("/orders", jsonBody(request)).unwrap()
    override suspend fun coupons(productId: String, count: Int) =
        http.get<ApiEnvelope<List<OrderCoupon>>>("/orders/coupons", mapOf("productId" to productId, "count" to count)).unwrap()
    override suspend fun list(status: OrderStatus?, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Order>>>("/orders", mapOf("status" to status?.id, "cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
    override suspend fun order(id: String) = http.get<ApiEnvelope<Order>>("/orders/$id").unwrap()
    override suspend fun cancel(id: String) = http.post<ApiEnvelope<Order>>("/orders/$id/cancel").unwrap()
    override suspend fun confirmReceipt(id: String) = http.post<ApiEnvelope<Order>>("/orders/$id/confirm").unwrap()
    override suspend fun shipping(id: String) = http.get<ApiEnvelope<Shipping>>("/orders/$id/shipping").unwrap()
}

class CreateOrderUseCase(private val repo: OrderRepository, private val events: EventBus) {
    suspend operator fun invoke(request: CreateOrderRequest): AppResult<Order> {
        val r = request.recipient.trimmed()
        val error = r.error() ?: tr("数量不正确", "Invalid quantity").takeIf { request.count !in 1..MAX_COUNT }
        if (error != null) return AppResult.Failure(AppError.Validation(error))
        return repo.create(request.copy(recipient = r)).onSuccess { events.post(OrderChanged(it)) }
    }

    companion object { const val MAX_COUNT = 99 }
}

class CancelOrderUseCase(private val repo: OrderRepository, private val events: EventBus) {
    suspend operator fun invoke(order: Order): AppResult<Order> =
        if (order.status != OrderStatus.UNPAID) AppResult.Failure(AppError.Validation(tr("只有待付款的订单可以取消", "Only unpaid orders can be cancelled")))
        else repo.cancel(order.id).onSuccess { events.post(OrderChanged(it)) }
}

class ConfirmReceiptUseCase(private val repo: OrderRepository, private val events: EventBus) {
    suspend operator fun invoke(order: Order): AppResult<Order> =
        if (order.status != OrderStatus.SHIPPED) AppResult.Failure(AppError.Validation(tr("只有待收货的订单可以确认收货", "Only shipped orders can be confirmed")))
        else repo.confirmReceipt(order.id).onSuccess { events.post(OrderChanged(it)) }
}
