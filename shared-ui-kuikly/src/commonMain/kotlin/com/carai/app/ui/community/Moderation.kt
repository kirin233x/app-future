package com.carai.app.ui.community

import androidx.compose.runtime.Composable
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.AppGraph
import com.carai.app.domain.community.Author
import com.carai.app.domain.community.ReportReason
import com.carai.app.domain.community.ReportRequest
import com.carai.app.domain.community.ReportTarget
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
            val choice = overlay.actionSheet(listOfNotNull(SheetAction("举报"), SheetAction("屏蔽 ${author.name}", destructive = true).takeIf { author.id.isNotEmpty() })) ?: return@launch
            if (!Router.ensure(LoginRequired)) return@launch
            if (choice == 0) {
                val reason = overlay.actionSheet(ReportReason.entries.map { SheetAction(it.title) }, "举报原因")?.let { ReportReason.entries[it] } ?: return@launch
                overlay.withLoading { graph.authorRepository.report(ReportRequest(target, targetId, reason)) }
                    .onSuccess { overlay.toast("已收到举报，我们会尽快处理") }.onFailure { overlay.toast(it.userMessage) }
            } else if (overlay.confirm("屏蔽 ${author.name}？", "你将不再看到 TA 的帖子、评论、评价和消息，可以在通知设置里解除", confirmText = "屏蔽")) {
                graph.blockAuthor(author)
                overlay.toast("已屏蔽")
            }
        }
    }
}
