package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 页码分页（后台列表、大屏表格；手机信息流用 [PagingList]）。页数多时折叠中间页码，按钮总数固定，点击时位置不跳。
 * @param current 从 1 开始
 * ```
 * Pagination(page, totalPages = 20) { page = it }
 * ```
 */
@Composable
fun Pagination(current: Int, totalPages: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
    if (totalPages <= 0) return
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space1, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        PageArrow(AppIcons.BACK, i18n("ui_previous_page"), current > 1) { onChange(current - 1) }
        pageWindow(current, totalPages).forEach { p -> if (p == null) PageGap() else PageNumber(p, p == current) { onChange(p) } }
        PageArrow(AppIcons.ARROW_RIGHT, i18n("ui_next_page"), current < totalPages) { onChange(current + 1) }
    }
}

/** 最多 7 格：首尾页固定，中间显示当前页附近；null = 省略号 */
internal fun pageWindow(current: Int, total: Int): List<Int?> {
    if (total <= 7) return (1..total).toList()
    return when {
        current <= 4 -> (1..5).toList() + null + total
        current >= total - 3 -> listOf(1, null) + (total - 4..total)
        else -> listOf(1, null, current - 1, current, current + 1, null, total)
    }
}

private val CellSize = 34.dp

@Composable
private fun PageNumber(page: Int, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) AppColors.brand else Color.Transparent, tween(AppMotion.FAST))
    Box(Modifier.height(AppDimens.touchTarget).widthIn(min = CellSize).a11y(selected = selected).clickable(enabled = !selected, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.height(CellSize).widthIn(min = CellSize).background(bg, RoundedCornerShape(AppDimens.radiusSmall)).padding(horizontal = AppDimens.space1), contentAlignment = Alignment.Center) {
            Text("$page", maxLines = 1, style = TextStyle(fontSize = AppFonts.caption, color = if (selected) AppColors.textOnBrand else AppColors.textBody, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal))
        }
    }
}

@Composable
private fun PageGap() = Box(Modifier.size(CellSize, AppDimens.touchTarget), contentAlignment = Alignment.Center) { AppIcon(AppIcons.MORE, size = AppDimens.iconS, tint = AppColors.textSecondary) }

@Composable
private fun PageArrow(icon: IconData, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(CellSize, AppDimens.touchTarget).a11y(label).clickable(enabled = enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        AppIcon(icon, size = AppDimens.iconS, tint = if (enabled) AppColors.textBody else AppColors.disabled)
    }
}

/**
 * 圆点指示器：当前点拉长，随翻页进度连续变化。
 * ```
 * PageDots(count) { pager.currentPage + pager.currentPageOffsetFraction }
 * ```
 */
@Composable
fun PageDots(count: Int, modifier: Modifier = Modifier, color: Color = AppColors.brand, idleColor: Color = AppColors.disabled.copy(alpha = 0.5f), position: () -> Float) {
    if (count <= 1) return
    Layout(
        content = {
            repeat(count) { Box(Modifier.background(idleColor, CircleShape)) }
            Box(Modifier.background(color, CircleShape))
        },
        modifier = modifier,
    ) { m, _ ->
        val dot = 6.dp.toPx()
        val long = 16.dp.toPx()
        val gap = 6.dp.toPx()
        val p = position().coerceIn(0f, count - 1f)
        // 离当前位置越近越长，总宽度不变
        val widths = List(count) { dot + (long - dot) * (1f - abs(it - p)).coerceIn(0f, 1f) }
        val h = dot.roundToInt()
        val dots = List(count) { m[it].measure(Constraints.fixed(widths[it].roundToInt(), h)) }
        val active = m[count].measure(Constraints.fixed(long.roundToInt(), h))
        layout((dot * (count - 1) + long + gap * (count - 1)).roundToInt(), h) {
            var x = 0f
            dots.forEachIndexed { i, d -> d.place(x.roundToInt(), 0); x += widths[i] + gap }
            active.place((p * (dot + gap)).roundToInt(), 0)
        }
    }
}
