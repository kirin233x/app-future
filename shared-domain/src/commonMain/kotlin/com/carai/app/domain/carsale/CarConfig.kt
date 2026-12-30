package com.carai.app.domain.carsale

import com.carai.app.core.util.Formats
import kotlinx.serialization.Serializable

/** 选好的一套配置，只记 id；名称和价格以 [SaleModel] 现在的为准 */
@Serializable
data class CarConfig(val modelId: String, val trimId: String = "", val paintId: String = "", val wheelId: String = "", val interiorId: String = "")

/** 一套配置对应的选项和总价。[changed] = true 表示选过的某一项已经下架，换成了标配 */
data class ConfigQuote(val config: CarConfig, val trim: SaleOption?, val paint: SalePaint?, val wheel: SaleOption?, val interior: SaleOption?, val changed: Boolean) {
    val totalCents: Long get() = listOfNotNull(trim?.priceCents, paint?.priceCents, wheel?.priceCents, interior?.priceCents).sum()

    /** 如「长续航版 · 星空蓝 · 21 寸锻造轮毂」 */
    val summary: String get() = listOfNotNull(trim?.name, paint?.name, wheel?.name).filter { it.isNotEmpty() }.joinToString(" · ")
}

/** 整车价格，到元为止：35980000 → 「¥359,800」 */
fun carPrice(cents: Long): String = "¥" + Formats.number(cents / 100.0)

private val ID = Regex("[A-Za-z0-9_-]{1,64}")

/** 能不能在 App 里选配 */
val SaleModel.configurable: Boolean get() = trims.isNotEmpty() && paints.isNotEmpty()

/** 按这款车现在的选项算价；没选的、已经下架的用第一项（标配） */
fun SaleModel.quote(config: CarConfig = CarConfig(id)): ConfigQuote {
    var changed = false
    fun <T> List<T>.pick(id: String, idOf: (T) -> String): T? = firstOrNull { idOf(it) == id } ?: firstOrNull().also { if (id.isNotEmpty() && it != null) changed = true }
    val trim = trims.pick(config.trimId) { it.id }
    val paint = paints.pick(config.paintId) { it.id }
    val wheel = wheels.pick(config.wheelId) { it.id }
    val interior = interiors.pick(config.interiorId) { it.id }
    return ConfigQuote(CarConfig(id, trim?.id.orEmpty(), paint?.id.orEmpty(), wheel?.id.orEmpty(), interior?.id.orEmpty()), trim, paint, wheel, interior, changed)
}

/** 去下定的网页，带上配置。只带选项 id 不带价格：价格以服务端为准 */
fun SaleModel.orderLink(config: CarConfig): String {
    if (orderUrl.isEmpty()) return ""
    val params = listOf("model" to id, "trim" to config.trimId, "paint" to config.paintId, "wheel" to config.wheelId, "interior" to config.interiorId).filter { ID.matches(it.second) }
    return orderUrl + (if ('?' in orderUrl) "&" else "?") + params.joinToString("&") { "${it.first}=${it.second}" }
}
