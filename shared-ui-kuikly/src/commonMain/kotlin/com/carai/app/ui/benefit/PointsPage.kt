package com.carai.app.ui.benefit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.paging.Paginator
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.user.PointRecord
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 我的积分：余额 + 变动明细 */
@Page(Pages.POINTS)
internal class PointsPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val assets = rememberResource(Unit) { graph.userRepository.assets() }
        val list = remember { Paginator<PointRecord>(scope, keyOf = { it.id }) { cursor, size -> graph.userRepository.pointRecords(cursor, size) } }
        LaunchedEffect(Unit) { list.refresh() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("我的积分", topInset)
            PagingList(
                list, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp, emptyText = "还没有积分记录",
                header = { item(key = "balance") { AppCard { Statistic("可用积分", assets.value?.points?.toDouble(), size = AppFonts.title * 1.6f) } } },
            ) { RecordRow(it) }
        }
    }

    @Composable
    private fun RecordRow(r: PointRecord) {
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    BodyText(r.title, maxLines = 1)
                    HintText(DateTimes.formatMillis(r.createdAtMillis), maxLines = 1)
                }
                val earned = r.points > 0
                Text(if (earned) "+${r.points}" else r.points.toString(), color = if (earned) AppColors.brand else AppColors.textPrimary, fontSize = AppFonts.title, fontWeight = FontWeight.Medium)
            }
        }
    }
}
