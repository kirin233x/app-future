package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

enum class TagStyle {
    /** 浅底 + 同色文字（默认，信息流里最常用） */
    SOFT,
    /** 实色底 + 白字：需要抢眼时用，一屏不超过一两个 */
    SOLID,
    /** 描边：和浅底标签并排时区分类别 */
    OUTLINE,
}

enum class TagSize { SMALL, MEDIUM, LARGE }

/**
 * 标签（「新品」「官方」「#话题」），只用于展示；可选中的筛选项用 [Chip]。
 * @param color 语义色，浅底自动取同色低透明度
 * @param onClose 不为空时显示关闭按钮（已选条件、搜索历史）
 * ```
 * Tag("新品", color = AppColors.danger, style = TagStyle.SOLID)
 * ```
 */
@Composable
fun Tag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AppColors.brand,
    style: TagStyle = TagStyle.SOFT,
    size: TagSize = TagSize.SMALL,
    icon: IconData? = null,
    pill: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    val height = when (size) { TagSize.SMALL -> 18.dp; TagSize.MEDIUM -> 24.dp; TagSize.LARGE -> 28.dp }
    val padding = when (size) { TagSize.SMALL -> 6.dp; TagSize.MEDIUM -> 8.dp; TagSize.LARGE -> 12.dp }
    val font = if (size == TagSize.LARGE) AppFonts.caption else AppFonts.tiny
    val iconSize = if (size == TagSize.LARGE) 14.dp else 12.dp
    val shape = RoundedCornerShape(if (pill) height / 2 else if (size == TagSize.SMALL) 4.dp else 6.dp)
    val fg = if (style == TagStyle.SOLID) AppColors.textOnBrand else color
    val surface = when (style) {
        TagStyle.SOFT -> Modifier.background(color.copy(alpha = if (AppColors.isDark) 0.2f else 0.1f))
        TagStyle.SOLID -> Modifier.background(color)
        TagStyle.OUTLINE -> Modifier.border(0.5.dp, color.copy(alpha = 0.6f), shape)
    }
    Row(
        modifier.height(height).clip(shape).then(surface)
            .let { if (onClick != null) it.throttleClick(onClick = onClick) else it }
            .padding(start = padding, end = if (onClose != null) 0.dp else padding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) AppIcon(icon, Modifier.padding(end = 3.dp), size = iconSize, tint = fg)
        Text(text, color = fg, fontSize = font, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onClose != null) {
            // 点击区撑满标签高度并加宽，视觉上只有一个小叉
            Box(Modifier.a11y(i18n("ui_remove")).throttleClick(onClick = onClose).fillMaxHeight().padding(start = 4.dp, end = padding - 2.dp), contentAlignment = Alignment.Center) {
                AppIcon(AppIcons.CLOSE, size = iconSize, tint = fg)
            }
        }
    }
}
