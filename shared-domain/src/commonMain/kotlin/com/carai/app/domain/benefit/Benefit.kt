package com.carai.app.domain.benefit

import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.SafeEnumSerializer
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.common.PageDto
import kotlinx.serialization.Serializable

enum class CouponStatus(val id: String, private val textId: String) {
    USABLE("usable", textId = "coupon_status_usable"), USED("used", textId = "coupon_status_used"), EXPIRED("expired", textId = "coupon_status_expired"),
    UNKNOWN("", textId = "coupon_status_unknown");

    val title: String get() = i18n(textId)


    object Safe : SafeEnumSerializer<CouponStatus>("CouponStatus", entries, UNKNOWN, { it.id })
}

private const val SOON_MS = 3 * 86_400_000L

/** 金额单位：分。[minSpendCents] 为 0 表示无门槛。[link] 去使用时打开的页面，由服务端下发 */
@Serializable
data class Coupon(
    val id: String, val title: String, val amountCents: Long, val minSpendCents: Long = 0, val scope: String = "",
    @Serializable(with = CouponStatus.Safe::class) val status: CouponStatus = CouponStatus.UNKNOWN,
    val expiresAtMillis: Long = 0, val link: String = "",
) {
    /** 三天内到期 */
    fun expiresSoon(nowMillis: Long) = status == CouponStatus.USABLE && expiresAtMillis - nowMillis in 0..SOON_MS
}

/** [current] / [target]：进度；达成后 [earnedAtMillis] 不为 null */
@Serializable
data class Medal(val id: String, val name: String, val description: String, val current: Int = 0, val target: Int = 1, val earnedAtMillis: Long? = null) {
    val earned: Boolean get() = earnedAtMillis != null
    val progress: Float get() = if (earned) 1f else if (target <= 0) 0f else (current.toFloat() / target).coerceIn(0f, 1f)
}

/** 用户权益：优惠券与车主勋章 */
interface BenefitRepository {
    suspend fun coupons(status: CouponStatus, cursor: String?, size: Int): AppResult<Page<Coupon>>
    suspend fun medals(): AppResult<List<Medal>>
}

class RemoteBenefitRepository(private val http: HttpClient) : BenefitRepository {
    override suspend fun coupons(status: CouponStatus, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Coupon>>>("/user/coupons", mapOf("status" to status.id, "cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
    override suspend fun medals() = http.get<ApiEnvelope<List<Medal>>>("/user/medals").unwrap()
}
