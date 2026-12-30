package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.throttleClick
import com.carai.app.ui.common.HeaderHeight
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/*
 * 购车几个页面共用的样子：深色底、两个大按钮、三项参数、小标题。都放在 OnPicture(dark) 里用，颜色跟着走
 */

/** 主按钮实心，次要的描边。文字放不下时按钮会变高，不截断 */
@Composable
internal fun PillButton(text: String, modifier: Modifier = Modifier, primary: Boolean = true, height: Dp = 50.dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(height / 2)
    val look = if (primary) Modifier.background(AppColors.textPrimary, shape) else Modifier.background(AppColors.textPrimary.copy(alpha = 0.06f), shape).border(1.dp, AppColors.textPrimary.copy(alpha = 0.4f), shape)
    Box(modifier.pressable(onClick = onClick).heightIn(min = height).clip(shape).then(look).padding(horizontal = AppDimens.space4, vertical = 7.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (primary) AppColors.pageBg else AppColors.textPrimary, fontSize = if (height >= 44.dp) AppFonts.subtitle else AppFonts.caption, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** 并排的几项：上面是值，下面是说明，中间有细线 */
@Composable
internal fun FactRow(facts: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        facts.forEachIndexed { i, (value, label) ->
            if (i > 0) Box(Modifier.width(1.dp).height(26.dp).background(AppColors.textPrimary.copy(alpha = 0.28f)))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(value, color = AppColors.textPrimary, fontSize = AppFonts.body, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(label, color = AppColors.textBody, fontSize = AppFonts.tiny, maxLines = 1)
            }
        }
    }
}

/** 小标题，右边可以带一个入口 */
@Composable
internal fun SaleSection(title: String, more: String = "", onMore: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = AppDimens.space3).heightIn(min = AppDimens.touchTarget), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = AppColors.textPrimary, fontSize = AppFonts.title, fontWeight = FontWeight.SemiBold)
        if (more.isNotEmpty()) Row(
            (if (onMore != null) Modifier.throttleClick(onClick = onMore) else Modifier).heightIn(min = AppDimens.touchTarget), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(more, color = AppColors.textSecondary, fontSize = AppFonts.caption)
            if (onMore != null) AppIcon(AppIcons.ARROW_RIGHT, size = 14.dp, tint = AppColors.textSecondary)
        }
    }
}

/** 盖在首屏画面上的顶栏：一开始全透明，往下滚时底色慢慢出现，内容不会从文字下面透出来 */
@Composable
internal fun FadingHeader(list: LazyListState, top: Float, content: @Composable () -> Unit) {
    val distance = with(LocalDensity.current) { 160.dp.toPx() }
    Box(Modifier.fillMaxWidth()) {
        // 第 0 项是下拉刷新，首屏是第 1 项
        Box(Modifier.matchParentSize().graphicsLayer {
            alpha = when (list.firstVisibleItemIndex) { 0 -> 0f; 1 -> (list.firstVisibleItemScrollOffset / distance).coerceIn(0f, 1f); else -> 1f }
        }.background(AppColors.pageBg))
        Box(Modifier.padding(top = top.dp)) { content() }
    }
}

/** 盖在画面上的返回栏，不带底色 */
@Composable
internal fun BackHeader(title: String = "", actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(HeaderHeight).padding(horizontal = AppDimens.space1), verticalAlignment = Alignment.CenterVertically) {
        AppIconButton(AppIcons.BACK, i18n("ui_back"), tint = AppColors.textPrimary) { Router.back() }
        Text(title, Modifier.weight(1f), color = AppColors.textPrimary, fontSize = AppFonts.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
        actions()
    }
}
