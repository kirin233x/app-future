package com.carai.app.ui.mall

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.tr
import com.carai.app.core.paging.Paginator
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.contract.AuthorBlocked
import com.carai.app.domain.contract.ReportTarget
import com.carai.app.domain.mall.Review
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.rememberModeration
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ImageGrid
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.RatingBar
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 商品评价列表。参数：id=商品 id */
@Page(Pages.REVIEWS)
internal class ReviewsPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val scope = rememberSafeScope()
        val moderation = rememberModeration(graph)
        val list = remember { Paginator<Review>(scope, keyOf = { it.id }) { cursor, size -> graph.mall.reviewRepository.reviews(id, cursor, size) } }
        LaunchedEffect(Unit) { list.refresh() }
        LaunchedEffect(Unit) { graph.core.events.events<AuthorBlocked>().collect { list.refresh() } }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("商品评价", "Reviews"), topInset)
            PagingList(
                list, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                verticalSpacing = 12.dp, emptyText = tr("暂无评价", "No reviews yet"),
            ) { r -> ReviewCard(r) { moderation(ReportTarget.REVIEW, r.id, r.author) } }
        }
    }

    @Composable
    private fun ReviewCard(r: Review, onMore: () -> Unit) {
        val overlay = LocalOverlay.current
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                Avatar(r.author.avatar, r.author.name, size = 32.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BodyText(r.author.name, maxLines = 1)
                    RatingBar(r.rating.toFloat(), size = 14.dp)
                }
                if (!r.mine) AppIconButton(AppIcons.MORE, tr("更多", "More"), size = ButtonSize.Small, tint = AppColors.textSecondary, onClick = onMore)
            }
            BodyText(r.content.ifEmpty { tr("没有填写文字评价", "No written review") })
            ImageGrid(r.images) { overlay.previewImages(r.images, it) }
            HintText(listOf(DateTimes.relative(DateTimes.fromMillis(r.createdAtMillis), graph.clock.now()), r.spec).filter { it.isNotEmpty() }.joinToString(" · "))
        }
    }
}
