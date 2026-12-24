package com.carai.app.domain.mall

import com.carai.app.core.cache.CacheStore
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.api.PageDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/** [link]：`carai://page?k=v` 或 https 链接，由服务端下发，点击走 `Router.openLink` */
@Serializable
data class MallBanner(val imageUrl: String, val title: String = "", val link: String = "")

@Serializable
data class MallCategory(val id: String, val name: String, val icon: String = "")

/** 首页配置：Banner + 分类 + 公告 */
@Serializable
data class MallHome(val banners: List<MallBanner> = emptyList(), val categories: List<MallCategory> = emptyList(), val notice: String = "")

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
)

interface MallRepository {
    /** 先发缓存再发最新数据 */
    fun home(): Flow<AppResult<MallHome>>
    suspend fun products(categoryId: String?, cursor: String?, size: Int): AppResult<Page<Product>>
    suspend fun product(id: String): AppResult<Product>
    suspend fun search(keyword: String, cursor: String?, size: Int): AppResult<Page<Product>>
}

class RemoteMallRepository(private val http: HttpClient, private val cache: CacheStore) : MallRepository {
    override fun home(): Flow<AppResult<MallHome>> =
        cache.load("mall:home", MallHome.serializer(), maxAgeMs = 10 * 60_000) { http.get<ApiEnvelope<MallHome>>("/mall/home").unwrap() }
            .map { r -> r.map { it.value } }

    override suspend fun products(categoryId: String?, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Product>>>("/products", mapOf("category" to categoryId, "cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }

    override suspend fun search(keyword: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Product>>>("/search/products", mapOf("q" to keyword, "cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }

    override suspend fun product(id: String) = http.get<ApiEnvelope<Product>>("/products/$id").unwrap()
}
