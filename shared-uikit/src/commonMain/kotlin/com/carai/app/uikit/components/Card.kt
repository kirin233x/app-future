package com.carai.app.uikit.components

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.shadow
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

enum class CardVariant {
    /** 白底无边框（默认，用在灰色页面背景上） */
    FILLED,
    /** 细描边：卡片和页面同色、或多张卡片紧挨时 */
    OUTLINED,
    /** 柔和投影：需要浮起来的重点卡片 */
    ELEVATED,
}

/**
 * 卡片。可选标题行：标题 + 副标题 + 右侧操作。
 * @param action 标题右侧的文字操作（「全部」），配合 [onAction]
 * @param onClick 整张卡片可点
 * @param brush 渐变背景（会员卡、活动卡），内容文字自己用浅色
 * ```
 * AppCard("我的车辆", action = "管理", onAction = { … }) { … }
 * ```
 */
@Composable
fun AppCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    variant: CardVariant = CardVariant.FILLED,
    brush: Brush? = null,
    contentPadding: PaddingValues = PaddingValues(AppDimens.space4),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(AppDimens.radiusCard)
    var m = modifier.fillMaxWidth()
    // 深色背景上看不出投影，改用描边区分层次
    if (variant == CardVariant.ELEVATED && !AppColors.isDark) m = m.shadow(6.dp, shape, clip = false, spotColor = AppColors.textPrimary.copy(alpha = 0.10f))
    m = m.clip(shape)
    m = when {
        brush != null -> m.background(brush)
        onClick != null -> m.pressableRow(base = AppColors.cardBg, onClick = onClick)
        else -> m.background(AppColors.cardBg)
    }
    if (variant == CardVariant.OUTLINED || variant == CardVariant.ELEVATED && AppColors.isDark) m = m.border(0.5.dp, AppColors.divider, shape)
    if (onClick != null && brush != null) m = m.throttleClick(onClick = onClick)
    Column(m.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        if (title != null) CardHeader(title, subtitle, action, onAction)
        content()
    }
}

@Composable
private fun CardHeader(title: String, subtitle: String?, action: String?, onAction: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = AppColors.textPrimary, fontSize = AppFonts.subtitle, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = AppColors.textSecondary, fontSize = AppFonts.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (action != null) MoreLink(action, onAction)
    }
}

/** 右侧「更多 ›」：文字与箭头居中对齐，点击区比文字大一圈 */
@Composable
internal fun MoreLink(text: String, onClick: (() -> Unit)?) {
    Row(
        (if (onClick != null) Modifier.throttleClick(onClick = onClick) else Modifier).padding(start = AppDimens.space4, top = AppDimens.space1, bottom = AppDimens.space1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = AppColors.textSecondary, fontSize = AppFonts.caption, maxLines = 1)
        AppIcon(AppIcons.ARROW_RIGHT, Modifier.padding(start = 2.dp), size = 12.dp, tint = AppColors.textSecondary)
    }
}

/** 分区标题：左标题（可带副标题），右「更多 ›」。用在卡片外 */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null, moreText: String = UiStrings.current.more, onMore: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = AppColors.textPrimary, fontSize = AppFonts.subtitle, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(subtitle.orEmpty(), Modifier.weight(1f).padding(start = AppDimens.space2), color = AppColors.textSecondary, fontSize = AppFonts.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onMore != null) MoreLink(moreText, onMore)
    }
}
