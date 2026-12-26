package com.carai.app.ui.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.contract.ViewedItem
import com.carai.app.domain.contract.ViewedKind
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SwipeAction
import com.carai.app.uikit.components.SwipeActionItem
import com.carai.app.uikit.components.rememberSwipeActionGroup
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
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 浏览记录：看过的帖子和商品，左滑删除一条，右上角清空。只存在本机 */
@Page(Pages.BROWSING)
internal class BrowsingPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val all by graph.user.browsing.items.collectAsState()
        val blocked by graph.messageApi.blocked.collectAsState(graph.messageApi.blockedNow)
        val items = all.filterNot { it.authorId in blocked }
        val swipe = rememberSwipeActionGroup()
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("me_browsing_history"), topInset) {
                if (items.isNotEmpty()) AppIconButton(AppIcons.DELETE, i18n("me_clear")) {
                    scope.launch { if (overlay.confirm(i18n("me_confirm_clear"), confirmText = i18n("me_clear"), destructive = true)) graph.user.browsing.clear() }
                }
            }
            if (items.isEmpty()) EmptyView(i18n("me_no_browsing_history"), icon = AppIcons.HISTORY)
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items, key = { it.key }) { v ->
                    Box(Modifier.clip(RoundedCornerShape(AppDimens.radiusCard))) {
                        SwipeAction(v.key, swipe, listOf(SwipeActionItem(i18n("common_delete"), AppColors.danger) { graph.user.browsing.remove(v) })) { ViewedRow(v) }
                    }
                }
            }
        }
    }

    @Composable
    private fun ViewedRow(v: ViewedItem) {
        AppCard(onClick = { Router.push(if (v.kind == ViewedKind.POST) Pages.POST_DETAIL else Pages.PRODUCT_DETAIL, mapOf("id" to v.id)) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    BodyText(v.title, maxLines = 2)
                    HintText("${v.kind.title} · ${DateTimes.relative(DateTimes.fromMillis(v.viewedAtMillis), graph.clock.now())}", maxLines = 1)
                }
                if (v.imageUrl.isNotEmpty()) AppImage(v.imageUrl, Modifier.size(56.dp).clip(RoundedCornerShape(AppDimens.radiusSmall)))
            }
        }
    }
}
