package com.carai.app.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.share.ShareContent
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.AppGraph
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.community.AddCommentUseCase
import com.carai.app.domain.community.Comment
import com.carai.app.domain.contract.ReportTarget
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.common.rememberModeration
import com.carai.app.ui.router.AppRoutes
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.PromptSpec
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.share.share
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.rememberViewModel
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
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
            val title = replyTo?.let { i18n("community_reply_to", it.author.name) } ?: i18n("community_write_comment")
            val text = overlay.prompt(PromptSpec(title, initial = vm.draft(replyTo), placeholder = i18n("community_comment_hint"), maxLength = AddCommentUseCase.MAX_LENGTH, confirmText = i18n("common_post"))) ?: return@launch
            overlay.withLoading { vm.comment(text, replyTo) }.onFailure { overlay.toast(it.userMessage) }
        }
    }

    fun delete(c: Comment) = scope.launch {
        if (!overlay.confirm(i18n("community_confirm_delete_comment"), confirmText = i18n("common_delete"), destructive = true)) return@launch
        overlay.withLoading { vm.delete(c) }.onSuccess { overlay.toast(i18n("community_deleted")) }.onFailure { overlay.toast(it.userMessage) }
    }

    val moderation = rememberModeration(graph)

    Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        AppTopBar(i18n("community_post"), topInset, showBack = showBack) {
            val p = state.post ?: return@AppTopBar
            Row {
                if (p.mine) AppIconButton(AppIcons.DELETE, i18n("common_delete")) {
                    scope.launch {
                        if (!overlay.confirm(i18n("community_confirm_delete_post"), i18n("community_cannot_undo"), confirmText = i18n("common_delete"))) return@launch
                        overlay.withLoading { vm.delete() }.onSuccess { overlay.toast(i18n("community_deleted")) }.onFailure { overlay.toast(it.userMessage) }
                    }
                }
                AppIconButton(AppIcons.STAR, if (p.favorited) i18n("common_unsave") else i18n("common_favorite"), tint = if (p.favorited) AppColors.warning else AppColors.textPrimary) {
                    if (Router.ensure(LoginRequired)) scope.launch {
                        vm.favorite().onSuccess { overlay.toast(if (it.favorited) i18n("common_saved_to_favorites") else i18n("common_removed_from_favorites")) }.onFailure { overlay.toast(it.userMessage) }
                    }
                }
                AppIconButton(AppIcons.SHARE, i18n("common_share")) {
                    scope.launch { overlay.share(ShareContent.Link(AppRoutes.shareUrl("/post/${p.id}"), i18n("community_share_title"), p.content, p.images.firstOrNull().orEmpty())) }
                }
                if (!p.mine) AppIconButton(AppIcons.MORE, i18n("common_more")) { moderation(ReportTarget.POST, id, p.author) }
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
                    emptyText = i18n("community_no_comments"),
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
                        item(key = "comments_title") { TitleText(i18n("community_comment_count", Formats.count(p.comments))) }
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
            HintText(comment.author.name + comment.replyTo?.let { i18n("community_replied_to", it.name) }.orEmpty())
            BodyText(comment.content)
            HintText(DateTimes.relative(DateTimes.fromMillis(comment.createdAtMillis), graph.clock.now()) + i18n("community_reply_suffix"))
        }
        if (comment.mine) AppIconButton(AppIcons.DELETE, i18n("common_delete"), size = ButtonSize.Small, tint = AppColors.textSecondary, onClick = onDelete)
        else AppIconButton(AppIcons.MORE, i18n("common_more"), size = ButtonSize.Small, tint = AppColors.textSecondary, onClick = onMore)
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
        HintText(i18n("community_say_something"))
    }
}
