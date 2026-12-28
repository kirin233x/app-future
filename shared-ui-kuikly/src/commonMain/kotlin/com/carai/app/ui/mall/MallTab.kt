package com.carai.app.ui.mall

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.isCircuitOpen
import com.carai.app.core.paging.Paginator
import com.carai.app.domain.AppGraph
import com.carai.app.domain.config.Flags
import com.carai.app.domain.mall.Product
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppTabRow
import com.carai.app.uikit.components.Banner
import com.carai.app.uikit.components.BannerItem
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.NoticeBar
import com.carai.app.uikit.components.PagingStaggeredGrid
import com.carai.app.uikit.components.PriceText
import com.carai.app.uikit.components.SearchBar
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.TabRowStyle
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.rememberResourceFlow
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.exposure
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.rememberExposure
import com.carai.app.uikit.util.rememberRestored
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.window.LocalWindowInfo
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.unit.dp

/** 精选：搜索 + Banner + 公告 + 分类筛选 + 双列商品 */
@Composable
internal fun MallTab(graph: AppGraph, insets: MainInsets) {
    val scope = rememberSafeScope()
    val openLink = rememberLinkOpener(WebScenes.ACTIVITY.id)
    val home = rememberResourceFlow { graph.mall.mallRepository.home() }
    val promos by remember { graph.remoteConfig.flow(Flags.MALL_PROMOS) }.collectAsState(graph.remoteConfig[Flags.MALL_PROMOS])
    var category by rememberRestored("mall.category")
    val products = remember(category) {
        val id = category
        Paginator<Product>(scope, keyOf = { it.id }) { cursor, size -> graph.mall.mallRepository.products(id, cursor, size) }
    }
    LaunchedEffect(products) { products.refresh() }
    // 恢复出来的分类可能已经下架
    LaunchedEffect(home.value) { home.value?.let { h -> if (h.categories.none { it.id == category }) category = null } }

    Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        Row(Modifier.fillMaxWidth().background(AppColors.cardBg).padding(start = 16.dp, end = 4.dp, top = (insets.top + 6).dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchBar("", {}, Modifier.weight(1f), placeholder = i18n("common_search_products"), onClick = { Router.push(Pages.SEARCH, mapOf("scene" to "mall")) })
            CartButton(graph)
        }
        val grid = rememberLazyStaggeredGridState()
        TabBarScrollEffect(grid)
        val exposure = rememberExposure { urls -> graph.core.tracker.exposure("mall_banner", mapOf("links" to home.value?.banners.orEmpty().filter { it.imageUrl in urls }.joinToString(",") { it.link.orEmpty() })) }
        PagingStaggeredGrid(
            products,
            Modifier.weight(1f),
            state = grid,
            key = { it.id },
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = insets.bottom.dp),
            emptyText = i18n("mall_empty_category"),
            header = {
                val h = home.value
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (h != null) {
                        if (promos && h.banners.isNotEmpty()) Banner(h.banners.map { BannerItem(it.imageUrl, it.link, it.title) }, aspectRatio = maxOf(2.4f, LocalWindowInfo.current.widthDp / 220f), showTitle = true, itemModifier = { Modifier.exposure(exposure, it.imageUrl, insets.bottom.dp) }) { openLink(it.link) }
                        if (promos && h.notice.isNotEmpty()) NoticeBar(h.notice)
                        AppTabRow(listOf(i18n("common_all")) + h.categories.map { it.name }, h.categories.indexOfFirst { it.id == category } + 1, scrollable = true, style = TabRowStyle.CAPSULE) { i ->
                            category = h.categories.getOrNull(i - 1)?.id
                        }
                    } else if (home.error?.isCircuitOpen == false) { // 熔断时重试也没用，直接隐藏，商品照常看
                        AppButton(i18n("mall_load_failed_tap_to_retry"), Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { home.reload() }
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
