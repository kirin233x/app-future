package com.carai.app.domain.carsale

import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppResult
import kotlinx.serialization.Serializable

/** 一种车漆。[swatch] 是色块颜色 `#RRGGBB`，[imageUrl] 是这个颜色的车（透明底，和 [SaleModel.sketchUrl] 同一个角度、同样大小） */
@Serializable
data class SalePaint(val id: String, val name: String = "", val swatch: String = "", val imageUrl: String = "")

/** 一项参数，如「续航」「702 km」 */
@Serializable
data class SaleSpec(val label: String, val value: String)

/**
 * 一款在售的车。[id] 就是链接里用的，如 `carai://car_model?id=X7`。
 * @property category 分类，如「SUV」；筛选项按服务端给的顺序出现
 * @property posterUrl 竖版全屏海报，车身中心在 60% 高度，上下各留 25% 放文字和按钮
 * @property widePosterUrl 横版海报，大屏用；没有时裁剪竖版的
 * @property lightPoster 海报是浅色的，上面用深色文字
 * @property price 直接显示的价格文字；没定价时为空，不显示
 * @property configUrl 选配网页
 */
@Serializable
data class SaleModel(
    val id: String,
    val name: String = id,
    val category: String = "",
    val slogan: String = "",
    val price: String = "",
    val posterUrl: String = "",
    val widePosterUrl: String = "",
    val lightPoster: Boolean = false,
    val specs: List<SaleSpec> = emptyList(),
    val sketchUrl: String = "",
    val paints: List<SalePaint> = emptyList(),
    val configUrl: String = "",
)

/** 链接里的车型可能是手写的，不区分大小写。已下架的返回 null */
fun List<SaleModel>.findModel(id: String): SaleModel? = firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }

fun List<SaleModel>.categories(): List<String> = map { it.category }.filter { it.isNotEmpty() }.distinct()

interface CarSaleRepository {
    /** 全部在售车型，不用登录 */
    suspend fun models(): AppResult<List<SaleModel>>
    /** 我的整车订单，新的在前 */
    suspend fun orders(): AppResult<List<CarOrder>>
    /** 别人的订单、不存在的订单都返回业务错误 */
    suspend fun order(id: String): AppResult<CarOrder>
}

class RemoteCarSaleRepository(private val http: HttpClient) : CarSaleRepository {
    override suspend fun models() = http.get<ApiEnvelope<List<SaleModel>>>("/car-models").unwrap()
    override suspend fun orders() = http.get<ApiEnvelope<List<CarOrder>>>("/car-orders").unwrap()
    override suspend fun order(id: String) = http.get<ApiEnvelope<CarOrder>>("/car-orders/$id").unwrap()
}
