package com.carai.app.ui.community

import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.height
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.AppGraph
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.community.Comment
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.PromptSpec
import com.carai.app.domain.community.AddCommentUseCase
import com.carai.app.domain.community.AuthorBlocked
import com.carai.app.domain.community.ReportTarget
import com.carai.app.uikit.components.ButtonSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 帖子详情 + 评论列表。参数：id */
@Page(Pages.POST_DETAIL)
internal class PostDetailPage : AppPage() {
    @Composable
    override fun Content() = PostDetail(graph, params.optString("id"), topInset, bottomInset)
}

/** 详情内容。独立页面与社区宽屏右栏共用；[showBack] = false 时不显示返回键；帖子删除、作者被屏蔽后调 [onClose] */
@Composable
internal fun PostDetail(graph: AppGraph, id: String, topInset: Float, bottomInset: Float, showBack: Boolean = true, onClose: () -> Unit = { Router.back() }) {
    val scope = rememberSafeScope()
    val overlay = LocalOverlay.current
    val post = rememberResource(id) { graph.communityRepository.post(id) }
    val comments = remember(id) { Paginator<Comment>(scope, keyOf = { it.id }) { cursor, size -> graph.communityRepository.comments(id, cursor, size) } }
    LaunchedEffect(comments) { comments.refresh() }
    // 发布失败的内容留着，再次打开时接着写
    var unsent by remember(id) { mutableStateOf("") }

    val moderation = rememberModeration(graph)
    LaunchedEffect(id) {
        graph.core.events.events<AuthorBlocked>().collect { e ->
            if (post.value?.author?.id == e.authorId) onClose()
            else comments.update { old -> old.filterNot { it.author.id == e.authorId } }
        }
    }

    Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        AppTopBar("帖子详情", topInset, showBack = showBack) {
            val p = post.value ?: return@AppTopBar
            Row {
                if (p.mine) AppIconButton(AppIcons.DELETE, "删除") {
                    scope.launch {
                        if (!overlay.confirm("删除这条动态？", "删除后不能恢复", confirmText = "删除")) return@launch
                        overlay.withLoading { graph.deletePost(p) }
                            .onSuccess { overlay.toast("已删除"); onClose() }.onFailure { overlay.toast(it.userMessage) }
                    }
                }
                AppIconButton(AppIcons.STAR, if (p.favorited) "取消收藏" else "收藏", tint = if (p.favorited) AppColors.warning else AppColors.textPrimary) {
                    if (Router.ensure(LoginRequired)) scope.launch {
                        graph.toggleFavorite(p).onSuccess { post.update(it); overlay.toast(if (it.favorited) "已收藏" else "已取消收藏") }.onFailure { overlay.toast(it.userMessage) }
                    }
                }
                AppIconButton(AppIcons.SHARE, "分享") { graph.core.system.share(p.content, "https://example.com/post/$id", "CarAI 社区") }
                if (!p.mine) AppIconButton(AppIcons.MORE, "更多") { moderation(ReportTarget.POST, id, p.author) }
            }
        }
        Box(Modifier.weight(1f)) {
            StateView(post.loadState, onRetry = post::reload) {
                val p = post.value ?: return@StateView
                PagingList(
                    comments,
                    key = { it.id },
                    contentPadding = readablePadding(top = 12.dp, bottom = 12.dp),
                    verticalSpacing = 12.dp,
                    emptyText = "还没有评论",
                    header = {
                        item(key = "post") {
                            AppCard {
                                PostBody(p, graph, onLike = {
                                    if (Router.ensure(LoginRequired, AgreementRequired(Agreements.COMMUNITY))) scope.launch {
                                        graph.toggleLike(p).onSuccess { post.update(it) }.onFailure { overlay.toast(it.userMessage) }
                                    }
                                })
                            }
                        }
                        item(key = "comments_title") { TitleText("评论 ${Formats.count(p.comments)}") }
                    },
                ) { c -> CommentRow(c, graph) { moderation(ReportTarget.COMMENT, c.id, c.author) } }
            }
        }
        BottomActionBar(bottomInset) {
            CommentEntry {
                val p = post.value ?: return@CommentEntry
                if (Router.ensure(LoginRequired, AgreementRequired(Agreements.COMMUNITY))) scope.launch {
                    val text = overlay.prompt(PromptSpec("写评论", initial = unsent, placeholder = "友善的评论会让人心情变好", maxLength = AddCommentUseCase.MAX_LENGTH, confirmText = "发布")) ?: return@launch
                    unsent = text
                    overlay.withLoading { graph.addComment(p, text) }
                        .onSuccess { c -> unsent = ""; post.update(p.copy(comments = p.comments + 1)); comments.update { listOf(c) + it } }
                        .onFailure { overlay.toast(it.userMessage) }
                }
            }
        }
    }
}

@Composable
private fun CommentRow(comment: Comment, graph: AppGraph, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Avatar(comment.author.avatar, comment.author.name, size = 30.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HintText(comment.author.name)
            BodyText(comment.content)
            HintText(DateTimes.relative(DateTimes.fromMillis(comment.createdAtMillis), graph.clock.now()))
        }
        if (!comment.mine) AppIconButton(AppIcons.MORE, "更多", size = ButtonSize.Small, tint = AppColors.textSecondary, onClick = onMore)
    }
}

/** 看起来像输入框的入口，点击后再打开真正的评论输入 */
@Composable
private fun CommentEntry(onClick: () -> Unit) {
    Row(
        Modifier.throttleClick(onClick = onClick).fillMaxWidth().height(40.dp).clip(CircleShape).background(AppColors.subtleBg).padding(horizontal = AppDimens.space4),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2),
    ) {
        AppIcon(AppIcons.EDIT, size = AppDimens.iconS, tint = AppColors.textSecondary)
        HintText("说点什么…")
    }
}
