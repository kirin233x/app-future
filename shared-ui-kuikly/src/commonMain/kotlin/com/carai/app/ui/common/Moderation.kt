package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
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
            val choice = overlay.actionSheet(listOfNotNull(SheetAction(i18n("common_report")), SheetAction(i18n("common_block", author.name), destructive = true).takeIf { author.id.isNotEmpty() })) ?: return@launch
            if (!Router.ensure(LoginRequired)) return@launch
            if (choice == 0) {
                val reason = overlay.actionSheet(ReportReason.entries.map { SheetAction(it.title) }, i18n("common_reason_for_reporting"))?.let { ReportReason.entries[it] } ?: return@launch
                overlay.withLoading { graph.communityApi.report(target, targetId, reason) }
                    .onSuccess { overlay.toast(i18n("common_reported")) }.onFailure { overlay.toast(it.userMessage) }
            } else if (overlay.confirm(i18n("common_confirm_block", author.name), i18n("common_block_effect"), confirmText = i18n("common_block_button"))) {
                graph.messageApi.block(author)
                overlay.toast(i18n("common_blocked"))
            }
        }
    }
}
