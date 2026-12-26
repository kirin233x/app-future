package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.tr
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.AppGraph
import com.carai.app.domain.contract.Author
import com.carai.app.domain.contract.ReportReason
import com.carai.app.domain.contract.ReportTarget
import com.carai.app.domain.router.LoginRequired
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.util.rememberSafeScope
import kotlinx.coroutines.launch

/** 「更多」菜单：举报内容、屏蔽作者。帖子、评论、商品评价、作者主页共用，匿名的只能举报；自己的内容不要显示入口 */
@Composable
internal fun rememberModeration(graph: AppGraph): (target: ReportTarget, targetId: String, author: Author) -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope("moderation")
    return { target, targetId, author ->
        scope.launch {
            val choice = overlay.actionSheet(listOfNotNull(SheetAction(tr("举报", "Report")), SheetAction(tr("屏蔽 ${author.name}", "Block ${author.name}"), destructive = true).takeIf { author.id.isNotEmpty() })) ?: return@launch
            if (!Router.ensure(LoginRequired)) return@launch
            if (choice == 0) {
                val reason = overlay.actionSheet(ReportReason.entries.map { SheetAction(it.title) }, tr("举报原因", "Reason for reporting"))?.let { ReportReason.entries[it] } ?: return@launch
                overlay.withLoading { graph.communityApi.report(target, targetId, reason) }
                    .onSuccess { overlay.toast(tr("已收到举报，我们会尽快处理", "Report received. We'll look into it soon.")) }.onFailure { overlay.toast(it.userMessage) }
            } else if (overlay.confirm(tr("屏蔽 ${author.name}？", "Block ${author.name}?"), tr("你将不再看到 TA 的帖子、评论、评价和消息，可以在通知设置里解除", "You will no longer see their posts, comments, reviews or messages. You can undo this in notification settings."), confirmText = tr("屏蔽", "Block"))) {
                graph.messageApi.block(author)
                overlay.toast(tr("已屏蔽", "Blocked"))
            }
        }
    }
}
