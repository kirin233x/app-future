package com.carai.app.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.paging.Paginator
import com.carai.app.domain.community.CreatePostUseCase
import com.carai.app.domain.community.Post
import com.carai.app.domain.community.PostChanged
import com.carai.app.domain.mall.Product
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.community.PostRemovedEffect
import com.carai.app.ui.community.PostRow
import com.carai.app.ui.community.rememberLikeAction
import com.carai.app.ui.mall.ProductCard
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.PagingStaggeredGrid
import com.carai.app.uikit.components.SearchBar
import com.carai.app.uikit.components.TabPager
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 搜索帖子和商品。没输入时显示历史和推荐词；参数 scene 决定先看哪个结果，q 直接搜索 */
@Page(Pages.SEARCH)
internal class SearchPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val fromMall = remember { params.optString("scene") == "mall" }
        val history = remember { graph.searchHistory(if (fromMall) "mall" else "community") }
        val recent by history.items.collectAsState()
        var input by remember { mutableStateOf(params.optString("q")) }
        // 已经发起搜索的词；null = 还没搜
        var keyword by remember { mutableStateOf(input.ifBlank { null }) }

        fun search(text: String) {
            val q = text.trim()
            if (q.isEmpty()) return
            input = q
            history.add(q)
            keyword = q
        }

        // 还没搜时标签直接放在页面上，浅色下标签底色和页面底色几乎一样，要用卡片底色
        Column(Modifier.fillMaxSize().background(if (keyword == null) AppColors.cardBg else AppColors.pageBg)) {
            Row(Modifier.fillMaxWidth().background(AppColors.cardBg).padding(top = topInset.dp, end = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIconButton(AppIcons.BACK, i18n("search_back")) { Router.back() }
                SearchBar(input, { input = it; if (it.isEmpty()) keyword = null }, Modifier.weight(1f), if (fromMall) i18n("common_search_products") else i18n("common_search_posts_and_topics"), onSearch = { search(it) }, autoFocus = keyword == null)
            }
            val q = keyword
            if (q != null) Results(q, fromMall)
            else Column(Modifier.padding(readablePadding(top = 16.dp)), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                if (recent.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TitleText(i18n("search_recent_searches"), Modifier.weight(1f))
                        AppIconButton(AppIcons.DELETE, i18n("search_clear_history")) { scope.launch { if (overlay.confirm(i18n("search_confirm_clear"))) history.clear() } }
                    }
                    ChipGroup(recent, emptySet(), { s -> s.firstOrNull()?.let { search(recent[it]) } })
                }
                TitleText(i18n("search_popular_searches"))
                val hot = if (fromMall) HOT_PRODUCTS else CreatePostUseCase.TOPICS
                ChipGroup(hot, emptySet(), { s -> s.firstOrNull()?.let { search(hot[it]) } })
            }
        }
    }

    @Composable
    private fun Results(keyword: String, productsFirst: Boolean) {
        val scope = rememberSafeScope("results")
        val posts = remember(keyword) { Paginator<Post>(scope, keyOf = { it.id }) { cursor, size -> graph.community.communityRepository.search(keyword, cursor, size) } }
        val products = remember(keyword) { Paginator<Product>(scope, keyOf = { it.id }) { cursor, size -> graph.mall.mallRepository.search(keyword, cursor, size) } }
        val like = rememberLikeAction(graph)
        LaunchedEffect(posts) {
            graph.core.events.events<PostChanged>().collect { e -> posts.updateItem({ it.id == e.post.id }) { e.post } }
        }
        PostRemovedEffect(graph, posts)
        TabPager(listOf(i18n("search_posts"), i18n("common_products")), Modifier.fillMaxSize(), state = rememberPagerState(if (productsFirst) 1 else 0) { 2 }) { page ->
            if (page == 0) {
                LaunchedEffect(posts) { posts.refresh() }
                PagingList(posts, key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp, emptyText = i18n("search_no_matching_posts"), emptyAction = { AskAssistant(keyword) }) { post ->
                    PostRow(post, graph, { Router.push(Pages.POST_DETAIL, mapOf("id" to it.id)) }) { like(post) }
                }
            } else {
                LaunchedEffect(products) { products.refresh() }
                PagingStaggeredGrid(products, key = { it.id }, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = (bottomInset + 16).dp), emptyText = i18n("search_no_matching_products"), emptyAction = { AskAssistant(keyword) }) { ProductCard(it) }
            }
        }
    }

    @Composable
    private fun AskAssistant(keyword: String) =
        AppButton(i18n("search_ask_assistant"), Modifier.width(180.dp), icon = AppIcons.SPARKLE, variant = ButtonVariant.Secondary) { Router.push(Pages.ASSISTANT, mapOf("q" to keyword)) }

    private companion object {
        /** 接口就绪后改为服务端下发 */
        val HOT_PRODUCTS = listOf(i18n("search_charger"), i18n("search_floor_mats"), i18n("search_phone_mount"), i18n("search_power_station"), i18n("search_sunshade"))
    }
}
