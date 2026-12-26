package com.carai.app.ui.community

import com.carai.app.core.i18n.tr
import com.carai.app.ui.contract.ModuleViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.paging.Paginator
import com.carai.app.domain.community.MyPostList
import com.carai.app.domain.community.Post
import com.carai.app.domain.community.PostChanged
import com.carai.app.domain.community.PostPublished
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.TabPager
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 我的发布 / 我的收藏（动态、商品）。参数：type=published|favorites。删除、取消收藏在详情页操作 */
@Page(Pages.MY_POSTS)
internal class MyPostsPage : AppPage() {
    @Composable
    override fun Content() {
        val type = MyPostList.of(params.optString("type"))
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(type.title, topInset)
            if (type == MyPostList.FAVORITES) TabPager(listOf(tr("动态", "Posts"), tr("商品", "Products")), Modifier.weight(1f)) { if (it == 0) PostList(type) else ModuleViews.favoriteProducts(graph, bottomInset) }
            else PostList(type, Modifier.weight(1f))
        }
    }

    @Composable
    private fun PostList(type: MyPostList, modifier: Modifier = Modifier) {
        val scope = rememberSafeScope()
        val list = remember { Paginator<Post>(scope, keyOf = { it.id }) { cursor, size -> graph.community.communityRepository.mine(type, cursor, size) } }
        val like = rememberLikeAction(graph)
        LaunchedEffect(Unit) { list.refresh() }
        LaunchedEffect(Unit) {
            graph.core.events.events<PostChanged>().collect { e ->
                if (type == MyPostList.FAVORITES && !e.post.favorited) list.update { old -> old.filterNot { it.id == e.post.id } }
                else list.updateItem({ it.id == e.post.id }) { e.post }
            }
        }
        if (type == MyPostList.PUBLISHED) LaunchedEffect(Unit) {
            graph.core.events.events<PostPublished>().collect { e -> if (list.state.value.loaded) list.update { old -> listOf(e.post) + old } }
        }
        PostRemovedEffect(graph, list)
        PagingList(
            list, modifier.fillMaxSize(), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp,
            emptyText = if (type == MyPostList.FAVORITES) tr("还没有收藏", "Nothing saved yet") else tr("还没有发布过动态", "No posts yet"),
            emptyAction = {
                if (type == MyPostList.FAVORITES) AppButton(tr("去社区看看", "Explore posts"), Modifier.width(180.dp)) { Router.toMain("community") }
                else AppButton(tr("去发布", "Create a post"), Modifier.width(180.dp), icon = AppIcons.EDIT) { Router.push(Pages.POST_EDITOR) }
            },
        ) { post -> PostRow(post, graph, { Router.push(Pages.POST_DETAIL, mapOf("id" to it.id)) }) { like(post) } }
    }
}
