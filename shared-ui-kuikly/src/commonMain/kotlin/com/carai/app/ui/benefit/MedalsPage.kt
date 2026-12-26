package com.carai.app.ui.benefit

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.tr
import com.carai.app.domain.benefit.Medal
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AdaptiveGrid
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ProgressBar
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import com.tencent.kuikly.core.annotations.Page

/** 车主勋章：已获得的点亮，没获得的显示进度 */
@Page(Pages.MEDALS)
internal class MedalsPage : AppPage() {
    @Composable
    override fun Content() {
        val medals = rememberResource(Unit) { graph.mall.benefitRepository.medals() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("车主勋章", "Badges"), topInset)
            StateView(medals.loadState, onRetry = medals::reload) {
                val list = medals.value.orEmpty()
                LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 16.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                    item { TitleText(tr("已获得 ${list.count { it.earned }} / ${list.size}", "${list.count { it.earned }} of ${list.size} earned")) }
                    item { AdaptiveGrid(150.dp) { list.forEach { MedalCard(it) } } }
                }
            }
        }
    }

    @Composable
    private fun MedalCard(m: Medal) {
        AppCard {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                AppIcon(AppIcons.MEDAL, size = 44.dp, tint = if (m.earned) AppColors.warning else AppColors.textSecondary)
                TitleText(m.name)
                Text(m.description, color = AppColors.textSecondary, fontSize = AppFonts.caption, lineHeight = 18.sp * AppFonts.scale, textAlign = TextAlign.Center, maxLines = 2)
                if (m.earned) HintText(tr("已获得", "Earned")) else {
                    ProgressBar(m.progress)
                    HintText("${m.current} / ${m.target}")
                }
            }
        }
    }
}
