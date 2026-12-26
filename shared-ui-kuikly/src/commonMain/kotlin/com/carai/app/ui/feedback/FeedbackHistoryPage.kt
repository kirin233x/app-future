package com.carai.app.ui.feedback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.core.paging.Paginator
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.feedback.Feedback
import com.carai.app.domain.feedback.FeedbackStatus
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ImageGrid
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 我的反馈：处理状态与官方回复 */
@Page(Pages.FEEDBACK_HISTORY)
internal class FeedbackHistoryPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val list = remember { Paginator<Feedback>(scope, keyOf = { it.id }) { cursor, size -> graph.user.feedbackRepository.history(cursor, size) } }
        LaunchedEffect(Unit) { list.refresh() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("feedback_my_feedback"), topInset)
            PagingList(list, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp, emptyText = i18n("feedback_no_feedback")) { f ->
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HintText("${f.type.title} · ${DateTimes.relative(DateTimes.fromMillis(f.createdAtMillis), graph.clock.now())}", Modifier.weight(1f), maxLines = 1)
                            Tag(f.status.title, color = if (f.status == FeedbackStatus.REPLIED) AppColors.success else AppColors.brand)
                        }
                        BodyText(f.content)
                        if (f.images.isNotEmpty()) ImageGrid(f.images) { overlay.previewImages(f.images, it) }
                        if (f.reply.isNotEmpty()) Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.subtleBg).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            HintText(i18n("feedback_official_reply"))
                            BodyText(f.reply)
                        }
                    }
                }
            }
        }
    }
}
