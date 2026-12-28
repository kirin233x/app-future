package com.carai.app.ui.runtime

import com.carai.app.ui.car.vehicleCardViews
import com.carai.app.ui.contract.ModuleViews
import com.carai.app.ui.mall.FavoriteProducts

/** 把各模块的界面装到 [ModuleViews]。只有这里同时认识提供方和使用方 */
internal fun installModuleViews() {
    ModuleViews.favoriteProducts = { graph, bottomInset -> FavoriteProducts(graph, bottomInset) }
    ModuleViews.cards = vehicleCardViews
}
