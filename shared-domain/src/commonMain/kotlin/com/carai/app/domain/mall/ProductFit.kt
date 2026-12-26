package com.carai.app.domain.mall

import com.carai.app.domain.contract.BrowsingApi
import com.carai.app.domain.contract.CarBrief
import com.carai.app.domain.contract.ViewedItem
import com.carai.app.domain.contract.ViewedKind

/** 商品装不装得上我的车 */
sealed interface ProductFit {
    data class Fits(val car: CarBrief) : ProductFit
    data class NotFits(val car: CarBrief) : ProductFit
}

/** 通用商品（没写适用车型）、没有车时返回 null，不用提示 */
fun Product.fitFor(car: CarBrief?): ProductFit? = when {
    car == null || fitModels.isEmpty() -> null
    fitModels.any { car.model == it || car.model.startsWith("$it ") } -> ProductFit.Fits(car)
    else -> ProductFit.NotFits(car)
}

/** 记一条看过的商品 */
fun BrowsingApi.record(product: Product) = record(ViewedItem(ViewedKind.PRODUCT, product.id, product.title, product.imageUrl))
