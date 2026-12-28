package com.carai.app.domain.mall

import com.carai.app.core.i18n.AppLocale
import com.carai.app.core.event.EventBus
import com.carai.app.core.json.jsonBody
import com.carai.app.core.result.onSuccess
import com.carai.app.core.cache.CacheStore
import com.carai.app.core.json.LenientListSerializer
import com.carai.app.core.json.LenientString
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.CircuitBreaker
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.common.PageDto
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/** [link]：`carai://page?k=v` 或 https 链接，由服务端下发，点击走 `Router.openLink` */
@Serializable
data class MallBanner(val imageUrl: String, val title: String = "", val link: String = "")

@Serializable
data class MallCategory(val id: String, val name: String, val icon: String = "")

/** 首页配置：Banner + 分类 + 公告。运营随时会改，某一项配错了只少那一项 */
@Serializable
data class MallHome(
    @Serializable(with = LenientListSerializer::class) val banners: List<MallBanner> = emptyList(),
    @Serializable(with = LenientListSerializer::class) val categories: List<MallCategory> = emptyList(),
    val notice: LenientString = "",
)

/** 金额单位：分 */
@Serializable
data class Product(
    val id: String,
    val title: String,
    val imageUrl: String,
    val priceCents: Long,
    val originalCents: Long? = null,
    val points: Long? = null,
    val tags: List<String> = emptyList(),
    val categoryId: String = "",
    val description: String = "",
    val images: List<String> = emptyList(),
    val specs: List<String> = emptyList(),
    val favorited: Boolean = false,
    val reviewCount: Int = 0,
    /** 平均分，1 到 5；没有评价时为 0 */
    val rating: Float = 0f,
    /** 适用的车系或车型，如「CarAI S1」适用于它的各个版本；空 = 不挑车型 */
    val fitModels: List<String> = emptyList(),
)

@Serializable
data class ProductFavoriteRequest(val favorited: Boolean)

/** 收藏或取消收藏了商品 */
data class ProductFavoriteChanged(val product: Product)

interface MallRepository {
    /** 先发缓存再发最新数据 */
    fun home(): Flow<AppResult<MallHome>>
    suspend fun products(categoryId: String?, cursor: String?, size: Int): AppResult<Page<Product>>
    suspend fun product(id: String): AppResult<Product>
    suspend fun favorite(id: String, favorited: Boolean): AppResult<Product>
    /** 我收藏的商品，新的在前 */
    suspend fun favorites(cursor: String?, size: Int): AppResult<Page<Product>>
    suspend fun search(keyword: String, cursor: String?, size: Int): AppResult<Page<Product>>
}

class RemoteMallRepository(private val http: HttpClient, private val cache: CacheStore, private val homeBreaker: CircuitBreaker) : MallRepository {
    override fun home(): Flow<AppResult<MallHome>> =
        cache.load("mall:home:${AppLocale.current.tag}", MallHome.serializer(), maxAgeMs = 10 * 60_000) { homeBreaker.run { http.get<ApiEnvelope<MallHome>>("/mall/home").unwrap() } }
            .map { r -> r.map { it.value } }

    override suspend fun products(categoryId: String?, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Product>>>("/products", mapOf("category" to categoryId, "cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }

    override suspend fun favorite(id: String, favorited: Boolean) =
        http.put<ApiEnvelope<Product>>("/products/$id/favorite", jsonBody(ProductFavoriteRequest(favorited))).unwrap()

    override suspend fun favorites(cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Product>>>("/user/favorite-products", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }

    override suspend fun search(keyword: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Product>>>("/search/products", mapOf("q" to keyword, "cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }

    override suspend fun product(id: String) = http.get<ApiEnvelope<Product>>("/products/$id").unwrap()
}

class ToggleProductFavoriteUseCase(private val repo: MallRepository, private val session: SessionManager, private val events: EventBus) {
    suspend operator fun invoke(product: Product): AppResult<Product> =
        session.sameLogin { repo.favorite(product.id, !product.favorited) }.onSuccess { events.post(ProductFavoriteChanged(it)) }
}
