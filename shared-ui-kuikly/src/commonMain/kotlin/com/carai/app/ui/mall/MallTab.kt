package com.carai.app.ui.mall

import com.carai.app.core.i18n.tr
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.components.TabRowStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.paging.Paginator
import com.carai.app.domain.web.WebScenes
import com.carai.app.domain.AppGraph
import com.carai.app.domain.mall.Product
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppTabRow
import com.carai.app.uikit.components.Banner
import com.carai.app.uikit.components.BannerItem
import com.carai.app.uikit.components.NoticeBar
import com.carai.app.uikit.components.PagingStaggeredGrid
import com.carai.app.uikit.components.PriceText
import com.carai.app.uikit.components.SearchBar
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.rememberResourceFlow
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.unit.dp

/** 精选：搜索 + Banner + 公告 + 分类筛选 + 双列商品 */
@Composable
internal fun MallTab(graph: AppGraph, insets: MainInsets) {
    val scope = rememberSafeScope()
    val openLink = rememberLinkOpener(WebScenes.ACTIVITY.id)
    val home = rememberResourceFlow { graph.mall.mallRepository.home() }
    var category by remember { mutableStateOf<String?>(null) }
    val products = remember(category) {
        val id = category
        Paginator<Product>(scope, keyOf = { it.id }) { cursor, size -> graph.mall.mallRepository.products(id, cursor, size) }
    }
    LaunchedEffect(products) { products.refresh() }

    Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        Box(Modifier.fillMaxWidth().background(AppColors.cardBg).padding(start = 16.dp, end = 16.dp, top = (insets.top + 6).dp, bottom = 8.dp)) {
            SearchBar("", {}, placeholder = tr("搜索商品", "Search products"), onClick = { Router.push(Pages.SEARCH, mapOf("scene" to "mall")) })
        }
        val grid = rememberLazyStaggeredGridState()
        TabBarScrollEffect(grid)
        PagingStaggeredGrid(
            products,
            Modifier.weight(1f),
            state = grid,
            key = { it.id },
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = insets.bottom.dp),
            emptyText = tr("该分类暂无商品", "No products in this category"),
            header = {
                val h = home.value
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (h != null) {
                        Banner(h.banners.map { BannerItem(it.imageUrl, it.link, it.title) }, aspectRatio = maxOf(2.4f, LocalWindowInfo.current.widthDp / 220f), showTitle = true) { openLink(it.link) }
                        if (h.notice.isNotEmpty()) NoticeBar(h.notice)
                        AppTabRow(listOf(tr("全部", "All")) + h.categories.map { it.name }, h.categories.indexOfFirst { it.id == category } + 1, scrollable = true, style = TabRowStyle.CAPSULE) { i ->
                            category = h.categories.getOrNull(i - 1)?.id
                        }
                    } else if (home.error != null) {
                        AppButton(tr("首页加载失败，点击重试", "Couldn't load. Tap to retry."), Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { home.reload() }
                    }
                }
            },
        ) { ProductCard(it) }
    }
}

@Composable
internal fun ProductCard(product: Product) {
    Column(
        Modifier.pressable { Router.push(Pages.PRODUCT_DETAIL, mapOf("id" to product.id)) }.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.cardBg),
    ) {
        AppImage(product.imageUrl, Modifier.fillMaxWidth().aspectRatio(1f))
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BodyText(product.title, maxLines = 2)
            if (product.tags.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { product.tags.forEach { Tag(it) } }
            PriceText(product.priceCents, originalCents = product.originalCents, points = product.points, size = AppFonts.subtitle)
        }
    }
}
