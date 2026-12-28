package com.carai.app.domain.mall

import com.carai.app.core.event.EventBus
import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.common.PageDto
import com.carai.app.domain.contract.Author
import com.carai.app.domain.order.Order
import com.carai.app.domain.order.OrderChanged
import com.carai.app.domain.session.SessionManager
import kotlinx.serialization.Serializable

/** 商品评价。匿名评价的 [author] 没有 id，名称由服务端处理，不会下发真实用户 */
@Serializable
data class Review(
    val id: String,
    val author: Author,
    val rating: Int,
    val content: String = "",
    val images: List<String> = emptyList(),
    val spec: String = "",
    val createdAtMillis: Long = 0,
    val mine: Boolean = false,
)

@Serializable
data class CreateReviewRequest(val rating: Int, val content: String = "", val images: List<String> = emptyList(), val anonymous: Boolean = false)

interface ReviewRepository {
    /** 商品的评价，新的在前；不含已屏蔽用户的 */
    suspend fun reviews(productId: String, cursor: String?, size: Int): AppResult<Page<Review>>
    /** 评价订单里的商品，每单一次；返回更新后的订单 */
    suspend fun submit(orderId: String, request: CreateReviewRequest): AppResult<Order>
}

class RemoteReviewRepository(private val http: HttpClient, private val isBlocked: (authorId: String) -> Boolean = { false }) : ReviewRepository {
    override suspend fun reviews(productId: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Review>>>("/products/$productId/reviews", mapOf("cursor" to cursor, "size" to size)).unwrap()
            .map { r -> r.copy(items = r.items.filterNot { isBlocked(it.author.id) }).toPage() }

    override suspend fun submit(orderId: String, request: CreateReviewRequest) =
        http.post<ApiEnvelope<Order>>("/orders/$orderId/review", jsonBody(request)).unwrap()
}

class SubmitReviewUseCase(private val repo: ReviewRepository, private val session: SessionManager, private val events: EventBus) {
    suspend operator fun invoke(order: Order, request: CreateReviewRequest): AppResult<Order> {
        val r = request.copy(content = request.content.trim())
        val error = when {
            !order.reviewable -> i18n("mall_not_reviewable")
            r.rating !in 1..5 -> i18n("mall_no_rating")
            r.content.length > MAX_LENGTH -> i18n("mall_max_length", MAX_LENGTH)
            r.images.size > MAX_IMAGES -> i18n("common_max_images", MAX_IMAGES)
            else -> null
        }
        if (error != null) return AppResult.Failure(AppError.Validation(error))
        return session.sameLogin { repo.submit(order.id, r) }.onSuccess { events.post(OrderChanged(it)) }
    }

    companion object {
        const val MAX_LENGTH = 500
        const val MAX_IMAGES = 9
    }
}
