package com.carai.app.ui.mall

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.tr
import com.carai.app.core.paging.Paginator
import com.carai.app.domain.AppGraph
import com.carai.app.domain.mall.Product
import com.carai.app.domain.mall.ProductFavoriteChanged
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.PagingStaggeredGrid
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

/** 我收藏的商品，嵌在「我的收藏」页（经 ModuleViews.favoriteProducts） */
@Composable
internal fun FavoriteProducts(graph: AppGraph, bottomInset: Float) {
    val scope = rememberSafeScope()
    val list = remember { Paginator<Product>(scope, keyOf = { it.id }) { cursor, size -> graph.mall.mallRepository.favorites(cursor, size) } }
    LaunchedEffect(Unit) { list.refresh() }
    LaunchedEffect(Unit) { graph.core.events.events<ProductFavoriteChanged>().collect { list.refresh() } }
    PagingStaggeredGrid(
        list, Modifier.fillMaxSize(), key = { it.id }, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = (bottomInset + 16).dp), emptyText = tr("还没有收藏商品", "No saved products"),
        emptyAction = { AppButton(tr("去商城看看", "Browse the shop"), Modifier.width(180.dp)) { Router.toMain("mall") } },
    ) { ProductCard(it) }
}
