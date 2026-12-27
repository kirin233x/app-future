package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.draw.rotate
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.layout.layoutId
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 高度展开 / 收起动画。收起动画结束后内容才移出组合；不用 AnimatedVisibility 是因为它在 Kuikly 上收缩效果不完整。
 * ```
 * ExpandVertically(showMore) { MoreOptions() }
 * ```
 */
@Composable
fun ExpandVertically(visible: Boolean, modifier: Modifier = Modifier, durationMs: Int = AppMotion.NORMAL, content: @Composable () -> Unit) {
    val fraction by animateFloatAsState(if (visible) 1f else 0f, tween(durationMs, easing = AppMotion.standard))
    if (!visible && fraction == 0f) return
    Layout(content = { Box { content() } }, modifier = modifier.clipToBounds()) { measurables, constraints ->
        val p = measurables[0].measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        layout(p.width, (p.height * fraction).roundToInt()) { p.place(0, 0) }
    }
}

/**
 * 折叠面板：点标题展开 / 收起，箭头跟着旋转。放进 [CellGroup] 自动加分割线。
 * 同时只允许展开一个时用 [Accordion]。
 */
@Composable
fun Collapse(
    title: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    value: String = "",
    icon: IconData? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val grouped = LocalInCellGroup.current
    val pad = if (grouped) CellPadding else 0.dp
    val angle by animateFloatAsState(if (expanded) 180f else 0f, tween(AppMotion.NORMAL, easing = AppMotion.standard))
    Column(modifier.layoutId(CellSlot(pad)).fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().a11y(state = if (expanded) i18n("ui_expanded") else i18n("ui_collapsed")).pressableRow(enabled) { onExpandedChange(!expanded) }.heightIn(min = 52.dp).padding(horizontal = pad, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) AppIcon(icon, Modifier.padding(end = AppDimens.space3), size = AppDimens.iconL, tint = if (enabled) AppColors.textPrimary else AppColors.disabled)
            Text(title, Modifier.weight(1f), color = if (enabled) AppColors.textPrimary else AppColors.disabled, fontSize = AppFonts.body)
            if (value.isNotEmpty()) Text(value, Modifier.padding(start = AppDimens.space2), color = AppColors.textSecondary, fontSize = AppFonts.caption, maxLines = 1)
            AppIcon(AppIcons.ARROW_DOWN, Modifier.padding(start = AppDimens.space2).rotate(angle), size = AppDimens.iconS, tint = AppColors.textSecondary)
        }
        ExpandVertically(expanded) {
            Box(Modifier.fillMaxWidth().padding(start = pad, end = pad, bottom = AppDimens.space4)) { content() }
        }
    }
}

/**
 * 手风琴（常见问题）：同时只展开一项，再次点击收起。
 * @param expandedIndex 当前展开的下标，-1 = 全部收起
 */
@Composable
fun Accordion(titles: List<String>, expandedIndex: Int, onExpandedChange: (Int) -> Unit, modifier: Modifier = Modifier, content: @Composable (index: Int) -> Unit) {
    CellGroup(modifier = modifier) {
        titles.forEachIndexed { i, title ->
            Collapse(title, expandedIndex == i, { open -> onExpandedChange(if (open) i else -1) }) { content(i) }
        }
    }
}
