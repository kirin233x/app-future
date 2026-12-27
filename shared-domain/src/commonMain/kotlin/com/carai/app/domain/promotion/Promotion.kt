package com.carai.app.domain.promotion

import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.json.LenientListSerializer
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppResult
import kotlinx.serialization.Serializable

/** 一条运营内容（开屏广告或首页弹窗），运营后台配置 */
@Serializable
data class Promotion(
    val id: String,
    val imageUrl: String,
    /** 点击打开的地址（carai:// 或 https://），空 = 点了没反应 */
    val link: String = "",
    /** 图片内容的文字说明，给读屏用 */
    val title: String = "",
    /** 商业广告要显示「广告」标识（广告法要求）；自己的活动、节日图不用 */
    val isAd: Boolean = false,
    /** 生效时间，epoch 毫秒，0 = 不限 */
    val startMs: Long = 0,
    val endMs: Long = 0,
    /** 一共最多展示几次，0 = 不限 */
    val maxTimes: Int = 0,
    /** 两次展示至少间隔几小时，0 = 不限 */
    val intervalHours: Int = 24,
    /** 开屏停留几秒 */
    val seconds: Int = 3,
    /** 图片文件的字节数，0 = 不检查。对不上的不展示（没下完、连着要登录的 Wi-Fi 时下到的是网页） */
    val imageBytes: Long = 0,
) {
    fun isActive(now: Long) = now >= startMs && (endMs == 0L || now < endMs)
}

/** 都按优先级排好序，展示第一条符合条件的；配错的那条跳过 */
@Serializable
data class Promotions(
    @Serializable(with = LenientListSerializer::class) val splash: List<Promotion> = emptyList(),
    @Serializable(with = LenientListSerializer::class) val popups: List<Promotion> = emptyList(),
)

interface PromotionRepository {
    suspend fun list(): AppResult<Promotions>
}

class RemotePromotionRepository(private val http: HttpClient) : PromotionRepository {
    override suspend fun list() = http.get<ApiEnvelope<Promotions>>("/app/promotions").unwrap()
}
