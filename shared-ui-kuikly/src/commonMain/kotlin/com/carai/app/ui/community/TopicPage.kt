package com.carai.app.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.tr
import com.carai.app.core.paging.Paginator
import com.carai.app.domain.community.Post
import com.carai.app.domain.community.PostChanged
import com.carai.app.domain.community.PostPublished
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 话题下的帖子，可以直接带着话题发帖。参数：name=话题名 */
@Page(Pages.TOPIC)
internal class TopicPage : AppPage() {
    @Composable
    override fun Content() {
        val name = params.optString("name")
        val scope = rememberSafeScope()
        val posts = remember { Paginator<Post>(scope, keyOf = { it.id }) { cursor, size -> graph.community.communityRepository.topicPosts(name, cursor, size) } }
        val like = rememberLikeAction(graph)
        LaunchedEffect(Unit) { posts.refresh() }
        LaunchedEffect(Unit) { graph.core.events.events<PostChanged>().collect { e -> posts.updateItem({ it.id == e.post.id }) { e.post } } }
        LaunchedEffect(Unit) {
            graph.core.events.events<PostPublished>().collect { e -> if (e.post.topic == name && posts.state.value.loaded) posts.update { listOf(e.post) + it } }
        }
        PostRemovedEffect(graph, posts)

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("# $name", topInset)
            PagingList(
                posts, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = 12.dp), verticalSpacing = 12.dp, emptyText = tr("还没有人聊这个话题", "No one has posted about this yet"),
            ) { post -> PostRow(post, graph, { Router.push(Pages.POST_DETAIL, mapOf("id" to it.id)) }, openTopic = false) { like(post) } }
            BottomActionBar(bottomInset) {
                AppButton(tr("参与话题", "Join the topic"), Modifier.fillMaxWidth(), icon = AppIcons.EDIT) { Router.push(Pages.POST_EDITOR, mapOf("topic" to name)) }
            }
        }
    }
}
