package com.carai.app.domain.carsale

import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppResult
import kotlinx.serialization.Serializable

/** 一种车漆。[swatch] 是色块颜色 `#RRGGBB`，[imageUrl] 是这个颜色的车（透明底，所有颜色同一个角度、同样大小） */
@Serializable
data class SalePaint(val id: String, val name: String = "", val swatch: String = "", val imageUrl: String = "", val priceCents: Long = 0)

/** 一个选项：版本、轮毂、内饰。版本的 [priceCents] 是整车价格，其他的是加价，0 表示标配 */
@Serializable
data class SaleOption(val id: String, val name: String = "", val hint: String = "", val priceCents: Long = 0)

/** 一条购车权益，[amount] 会放大显示，如「选装基金」「10,000」「元」 */
@Serializable
data class SaleBenefit(val text: String, val amount: String = "", val suffix: String = "")

/** 一个配置亮点 */
@Serializable
data class SaleFeature(val title: String, val hint: String = "", val imageUrl: String = "")

/** 一项参数，如「续航」「702 km」 */
@Serializable
data class SaleSpec(val label: String, val value: String)

/**
 * 一款在售的车。[id] 就是链接里用的，如 `carai://car_model?id=X7`。
 * @property category 分类，如「SUV」；筛选项按服务端给的顺序出现
 * @property posterUrl 竖版全屏海报，车身中心在 60% 高度，上下各留 25% 放文字和按钮
 * @property widePosterUrl 横版海报，大屏用；没有时裁剪竖版的
 * @property lightPoster 海报是浅色的，上面用深色文字
 * @property slogan 一句定位，如「六座旗舰 SUV」
 * @property price 直接显示的起售价；没定价时为空，不显示
 * @property benefitText 价格后面的一句，如「购车权益至高 38,000 元」
 * @property specs 海报上最多显示三项
 * @property trims 版本；为空表示还不能选配
 * @property orderUrl 下定网页，打开时带上选好的配置，见 [orderLink]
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
    val benefitText: String = "",
    val benefits: List<SaleBenefit> = emptyList(),
    val benefitPeriod: String = "",
    val features: List<SaleFeature> = emptyList(),
    val advisorPhone: String = "",
    val detailUrl: String = "",
    val trims: List<SaleOption> = emptyList(),
    val paints: List<SalePaint> = emptyList(),
    val wheels: List<SaleOption> = emptyList(),
    val interiors: List<SaleOption> = emptyList(),
    val orderUrl: String = "",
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
