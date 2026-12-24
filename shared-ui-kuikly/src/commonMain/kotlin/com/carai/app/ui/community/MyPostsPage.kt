package com.carai.app.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.paging.Paginator
import com.carai.app.domain.community.MyPostList
import com.carai.app.domain.community.Post
import com.carai.app.domain.community.PostChanged
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 我的发布 / 我的收藏。参数：type=published|favorites。删除、取消收藏在帖子详情里操作 */
@Page(Pages.MY_POSTS)
internal class MyPostsPage : AppPage() {
    @Composable
    override fun Content() {
        val type = MyPostList.of(params.optString("type"))
        val scope = rememberSafeScope()
        val list = remember { Paginator<Post>(scope, keyOf = { it.id }) { cursor, size -> graph.communityRepository.mine(type, cursor, size) } }
        val like = rememberLikeAction(graph)
        LaunchedEffect(Unit) { list.refresh() }
        LaunchedEffect(Unit) {
            graph.core.events.events<PostChanged>().collect { e ->
                if (type == MyPostList.FAVORITES && !e.post.favorited) list.update { old -> old.filterNot { it.id == e.post.id } }
                else list.updateItem({ it.id == e.post.id }) { e.post }
            }
        }
        PostRemovedEffect(graph, list)
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(type.title, topInset)
            PagingList(
                list, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp,
                emptyText = if (type == MyPostList.FAVORITES) "还没有收藏" else "还没有发布过动态",
            ) { post -> PostRow(post, graph, { Router.push(Pages.POST_DETAIL, mapOf("id" to it.id)) }) { like(post) } }
        }
    }
}
