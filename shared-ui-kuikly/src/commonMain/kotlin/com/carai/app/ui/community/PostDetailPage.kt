package com.carai.app.ui.community

import com.carai.app.ui.common.CommonTexts
import com.carai.app.ui.common.rememberModeration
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
import androidx.compose.runtime.collectAsState
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.rememberViewModel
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
import com.carai.app.ui.router.AppRoutes
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.PromptSpec
import com.carai.app.domain.community.AddCommentUseCase
import com.carai.app.domain.contract.ReportTarget
import com.carai.app.uikit.components.ButtonSize
import androidx.compose.runtime.getValue
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.LoadState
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
    val vm = rememberViewModel(id) { graph.community.postDetailViewModel(id, it) }
    val state by vm.state.collectAsState()
    LaunchedEffect(state.closed) { if (state.closed) onClose() }

    fun write(replyTo: Comment? = null) {
        if (Router.ensure(LoginRequired, AgreementRequired(Agreements.COMMUNITY))) scope.launch {
            val title = replyTo?.let { CommunityTexts.replyTo(it.author.name) } ?: CommunityTexts.writeComment
            val text = overlay.prompt(PromptSpec(title, initial = vm.draft(replyTo), placeholder = CommunityTexts.commentHint, maxLength = AddCommentUseCase.MAX_LENGTH, confirmText = CommonTexts.post)) ?: return@launch
            overlay.withLoading { vm.comment(text, replyTo) }.onFailure { overlay.toast(it.userMessage) }
        }
    }

    fun delete(c: Comment) = scope.launch {
        if (!overlay.confirm(CommunityTexts.confirmDeleteComment, confirmText = CommonTexts.delete, destructive = true)) return@launch
        overlay.withLoading { vm.delete(c) }.onSuccess { overlay.toast(CommunityTexts.deleted) }.onFailure { overlay.toast(it.userMessage) }
    }

    val moderation = rememberModeration(graph)

    Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        AppTopBar(CommunityTexts.post, topInset, showBack = showBack) {
            val p = state.post ?: return@AppTopBar
            Row {
                if (p.mine) AppIconButton(AppIcons.DELETE, CommonTexts.delete) {
                    scope.launch {
                        if (!overlay.confirm(CommunityTexts.confirmDeletePost, CommunityTexts.cannotUndo, confirmText = CommonTexts.delete)) return@launch
                        overlay.withLoading { vm.delete() }.onSuccess { overlay.toast(CommunityTexts.deleted) }.onFailure { overlay.toast(it.userMessage) }
                    }
                }
                AppIconButton(AppIcons.STAR, if (p.favorited) CommonTexts.unsave else CommonTexts.favorite, tint = if (p.favorited) AppColors.warning else AppColors.textPrimary) {
                    if (Router.ensure(LoginRequired)) scope.launch {
                        vm.favorite().onSuccess { overlay.toast(if (it.favorited) CommonTexts.savedToFavorites else CommonTexts.removedFromFavorites) }.onFailure { overlay.toast(it.userMessage) }
                    }
                }
                AppIconButton(AppIcons.SHARE, CommonTexts.share) { graph.core.system.share(p.content, AppRoutes.shareUrl("/post/${p.id}"), CommunityTexts.shareTitle) }
                if (!p.mine) AppIconButton(AppIcons.MORE, CommonTexts.more) { moderation(ReportTarget.POST, id, p.author) }
            }
        }
        Box(Modifier.weight(1f)) {
            StateView(LoadState.of(state.post, state.error), onRetry = vm::load) {
                val p = state.post ?: return@StateView
                PagingList(
                    vm.comments,
                    key = { it.id },
                    contentPadding = readablePadding(top = 12.dp, bottom = 12.dp),
                    verticalSpacing = 12.dp,
                    emptyText = CommunityTexts.noComments,
                    header = {
                        item(key = "post") {
                            AppCard {
                                PostBody(p, graph, onLike = {
                                    if (Router.ensure(LoginRequired, AgreementRequired(Agreements.COMMUNITY))) scope.launch {
                                        vm.like().onFailure { overlay.toast(it.userMessage) }
                                    }
                                })
                            }
                        }
                        item(key = "comments_title") { TitleText(CommunityTexts.commentCount(Formats.count(p.comments))) }
                    },
                ) { c -> CommentRow(c, graph, onReply = { write(c) }, onDelete = { delete(c) }) { moderation(ReportTarget.COMMENT, c.id, c.author) } }
            }
        }
        // 帖子没加载出来（已删除、断网）时没有东西可评论
        if (state.post != null) BottomActionBar(bottomInset) { CommentEntry { write() } }
    }
}

@Composable
private fun CommentRow(comment: Comment, graph: AppGraph, onReply: () -> Unit, onDelete: () -> Unit, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Avatar(comment.author.avatar, comment.author.name, size = 30.dp)
        Column(Modifier.weight(1f).throttleClick(onClick = onReply), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HintText(comment.author.name + comment.replyTo?.let { CommunityTexts.repliedTo(it.name) }.orEmpty())
            BodyText(comment.content)
            HintText(DateTimes.relative(DateTimes.fromMillis(comment.createdAtMillis), graph.clock.now()) + CommunityTexts.replySuffix)
        }
        if (comment.mine) AppIconButton(AppIcons.DELETE, CommonTexts.delete, size = ButtonSize.Small, tint = AppColors.textSecondary, onClick = onDelete)
        else AppIconButton(AppIcons.MORE, CommonTexts.more, size = ButtonSize.Small, tint = AppColors.textSecondary, onClick = onMore)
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
        HintText(CommunityTexts.saySomething)
    }
}
