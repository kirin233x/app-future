package com.carai.app.ui.community

import com.carai.app.core.i18n.tr
import com.carai.app.ui.common.rememberModeration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.util.Formats
import com.carai.app.domain.AppGraph
import com.carai.app.domain.community.AuthorProfile
import com.carai.app.domain.community.Post
import com.carai.app.domain.community.PostChanged
import com.carai.app.domain.contract.ReportTarget
import com.carai.app.domain.router.LoginRequired
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 作者主页：资料、关注、TA 的帖子。参数：id */
@Page(Pages.AUTHOR)
internal class AuthorPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val scope = rememberSafeScope()
        val profile = rememberResource(id) { graph.community.authorRepository.profile(id) }
        val blocked by graph.messageApi.blocked.collectAsState(graph.messageApi.blockedNow)
        val posts = remember { Paginator<Post>(scope, keyOf = { it.id }) { cursor, size -> graph.community.authorRepository.posts(id, cursor, size) } }
        val like = rememberLikeAction(graph)
        val moderation = rememberModeration(graph)
        LaunchedEffect(Unit) { posts.refresh() }
        LaunchedEffect(Unit) { graph.core.events.events<PostChanged>().collect { e -> posts.updateItem({ it.id == e.post.id }) { e.post } } }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(profile.value?.author?.name ?: tr("作者主页", "Profile"), topInset) {
                val author = profile.value?.author
                if (author != null && id !in blocked) AppIconButton(AppIcons.MORE, tr("更多", "More")) { moderation(ReportTarget.AUTHOR, id, author) }
            }
            Box(Modifier.weight(1f)) {
                StateView(profile.loadState, onRetry = profile::reload) {
                    val p = profile.value ?: return@StateView
                    if (id in blocked) EmptyView(tr("你已屏蔽 ${p.author.name}", "You blocked ${p.author.name}")) {
                        // 屏蔽期间没有加载过的内容要补上
                        AppButton(tr("解除屏蔽", "Unblock"), variant = ButtonVariant.Secondary) { graph.messageApi.unblock(id); scope.launch { posts.refresh() } }
                    }
                    else PagingList(
                        posts, key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp, emptyText = tr("还没有发布过动态", "No posts yet"),
                        header = { item(key = "profile") { ProfileCard(p) { profile.update(it) } } },
                    ) { post -> PostRow(post, graph, { Router.push(Pages.POST_DETAIL, mapOf("id" to it.id)) }, openAuthor = false) { like(post) } }
                }
            }
        }
    }

    @Composable
    private fun ProfileCard(p: AuthorProfile, onChanged: (AuthorProfile) -> Unit) {
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                Avatar(p.author.avatar, p.author.name, size = 56.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                        TitleText(p.author.name)
                        if (p.author.badge.isNotEmpty()) Tag(p.author.badge)
                    }
                    HintText(tr("${Formats.count(p.posts)} 动态 · ${Formats.count(p.followers)} 粉丝 · ${Formats.count(p.following)} 关注", "${Formats.count(p.posts)} posts · ${Formats.count(p.followers)} followers · ${Formats.count(p.following)} following"), maxLines = 2)
                }
                FollowButton(graph, p, onChanged)
            }
            if (p.bio.isNotEmpty()) HintText(p.bio)
        }
    }
}

/** 关注 / 已关注；作者主页和我的关注共用 */
@Composable
internal fun FollowButton(graph: AppGraph, p: AuthorProfile, onChanged: (AuthorProfile) -> Unit = {}) {
    val scope = rememberSafeScope()
    val overlay = LocalOverlay.current
    var busy by remember { mutableStateOf(false) }
    AppButton(if (p.followed) tr("已关注", "Following") else tr("关注", "Follow"), size = ButtonSize.Small, variant = if (p.followed) ButtonVariant.Secondary else ButtonVariant.Primary, loading = busy) {
        if (Router.ensure(LoginRequired)) scope.launch {
            busy = true
            graph.community.toggleFollow(p).onSuccess(onChanged).onFailure { overlay.toast(it.userMessage) }
            busy = false
        }
    }
}
