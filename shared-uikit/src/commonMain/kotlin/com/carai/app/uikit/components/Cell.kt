package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.SubcomposeLayout
import com.tencent.kuikly.compose.ui.layout.layoutId
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** 子项声明自己撑满分组宽度，并告诉分组分割线从哪里开始 */
internal data class CellSlot(val dividerIndent: Dp)

internal val LocalInCellGroup = staticCompositionLocalOf { false }

/** 分组内容的左右边距 */
internal val CellPadding = AppDimens.space4

/**
 * 分组列表卡片：一组 [ListItem]（或任意一行内容），**自动加分割线**，不用再手写 AppDivider。
 * 条件渲染的行（`if (debug) ListItem(..)`）也能正确处理首尾。
 * @param title 卡片上方的小标题；[footer] 卡片下方的说明文字
 * @param divider false = 不画分割线
 * ```
 * CellGroup("通用") {
 *     ListItem("清除缓存", "128MB", onClick = { clear() })
 *     ListItem("关于我们", icon = AppIcons.INFO, onClick = { about() })
 * }
 * ```
 */
@Composable
fun CellGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    footer: String? = null,
    divider: Boolean = true,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
        if (title != null) Text(title, Modifier.padding(horizontal = CellPadding), color = AppColors.textSecondary, fontSize = AppFonts.caption)
        CompositionLocalProvider(LocalInCellGroup provides true) {
            CellStack(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg), divider, content)
        }
        if (footer != null) Text(footer, Modifier.padding(horizontal = CellPadding), color = AppColors.textSecondary, fontSize = AppFonts.tiny, lineHeight = 16.sp * AppFonts.scale)
    }
}

/** 竖向排列子项，量出实际有几行之后再补分割线 */
@Composable
private fun CellStack(modifier: Modifier, divider: Boolean, content: @Composable () -> Unit) {
    SubcomposeLayout(modifier) { constraints ->
        val pad = CellPadding.roundToPx()
        val width = constraints.maxWidth
        val rows = subcompose("rows", content).map { m ->
            val slot = m.layoutId as? CellSlot
            val inset = if (slot != null) 0 else pad
            val placeable = m.measure(Constraints(minWidth = width - inset * 2, maxWidth = width - inset * 2))
            Triple(placeable, inset, slot?.dividerIndent?.roundToPx() ?: pad)
        }.filter { it.first.height > 0 }
        val lines = if (!divider || rows.size < 2) emptyList() else subcompose("dividers") { repeat(rows.size - 1) { AppDivider() } }
            .mapIndexed { i, m -> (width - rows[i + 1].third).coerceAtLeast(0).let { m.measure(Constraints.fixedWidth(it)) } }
        layout(width, rows.sumOf { it.first.height }) {
            var y = 0
            rows.forEachIndexed { i, (row, inset, indent) ->
                row.place(inset, y)
                if (i > 0) lines.getOrNull(i - 1)?.place(indent, y)
                y += row.height
            }
        }
    }
}

/**
 * 列表项。单行高 52、带副标题高 68（文字更多时自动撑高），左右元素始终垂直居中。
 * 放进 [CellGroup] 自动有边距、分割线和整行按压反馈；也可以单独放在 AppCard 里。
 * @param value 右侧灰色文字；复杂内容用 [trailing]
 * @param icon 左侧图标；头像 / 图片用 [leading]
 * @param badge 右侧角标："" 红点，其他显示文字
 * @param showArrow 可点击时默认显示箭头
 * @param danger 危险操作（注销、删除），标题变红
 */
@Composable
fun ListItem(
    title: String,
    value: String = "",
    showArrow: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleMaxLines: Int = 2,
    icon: IconData? = null,
    iconTint: Color = AppColors.textPrimary,
    badge: String? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val grouped = LocalInCellGroup.current
    val pad = if (grouped) CellPadding else 0.dp
    val hasIcon = leading == null && icon != null
    val titleColor = when { !enabled -> AppColors.disabled; danger -> AppColors.danger; else -> AppColors.textPrimary }
    val secondary = if (enabled) AppColors.textSecondary else AppColors.disabled
    Row(
        modifier.layoutId(CellSlot(pad + if (hasIcon) AppDimens.iconL + AppDimens.space3 else 0.dp))
            .fillMaxWidth()
            .let { if (onClick != null) it.pressableRow(enabled, onClick = onClick) else it }
            .heightIn(min = if (subtitle != null) 68.dp else 52.dp)
            .padding(horizontal = pad, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) Box(Modifier.padding(end = AppDimens.space3)) { leading() }
        else if (icon != null) AppIcon(icon, Modifier.padding(end = AppDimens.space3), size = AppDimens.iconL, tint = if (enabled) (if (danger) AppColors.danger else iconTint) else AppColors.disabled)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = titleColor, fontSize = AppFonts.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = secondary, fontSize = AppFonts.caption, lineHeight = 18.sp * AppFonts.scale, maxLines = subtitleMaxLines, overflow = TextOverflow.Ellipsis)
        }
        if (value.isNotEmpty()) {
            Text(value, Modifier.padding(start = AppDimens.space3).widthIn(max = 200.dp), color = secondary, fontSize = AppFonts.caption, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
        }
        if (badge != null) Badge(badge, Modifier.padding(start = AppDimens.space2))
        if (trailing != null) Box(Modifier.padding(start = AppDimens.space3)) { trailing() }
        if (showArrow && onClick != null) AppIcon(AppIcons.ARROW_RIGHT, Modifier.padding(start = AppDimens.space1), size = AppDimens.iconS, tint = AppColors.disabled)
    }
}
