package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.shadow
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.layout.layout
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 分段选择器（两到四个选项的切换，如「日 / 周 / 月」），选中块平移过去。宽度需要是确定的（`fillMaxWidth()` 或 `width()`）。
 * `SegmentedControl(listOf("经济", "舒适", "运动"), mode, Modifier.fillMaxWidth()) { mode = it }`
 */
@Composable
fun SegmentedControl(options: List<String>, selectedIndex: Int, modifier: Modifier = Modifier, enabled: Boolean = true, onSelect: (Int) -> Unit) {
    val pos by animateFloatAsState(selectedIndex.toFloat(), tween(AppMotion.NORMAL, easing = AppMotion.standard))
    val thumb = if (AppColors.isDark) AppColors.track else AppColors.cardBg
    Layout(
        content = {
            Box(Modifier.shadow(2.dp, RoundedCornerShape(SEGMENT_RADIUS)).clip(RoundedCornerShape(SEGMENT_RADIUS)).background(thumb))
            options.forEachIndexed { i, text ->
                val on = i == selectedIndex
                val color by animateColorAsState(if (on) AppColors.textPrimary else AppColors.textSecondary, tween(AppMotion.FAST))
                Box(Modifier.a11y(selected = on).plainClick(enabled) { if (!on) onSelect(i) }, contentAlignment = Alignment.Center) {
                    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(AppFonts.caption, color, if (on) FontWeight.Medium else FontWeight.Normal))
                }
            }
        },
        modifier = modifier.alpha(if (enabled) 1f else DISABLED_ALPHA).clip(RoundedCornerShape(AppDimens.radiusSmall))
            .background(if (AppColors.isDark) AppColors.subtleBg else AppColors.divider).padding(SEGMENT_PADDING),
    ) { measurables, constraints ->
        val n = options.size.coerceAtLeast(1)
        val w = constraints.maxWidth / n
        val h = 32.dp.roundToPx()
        val placeables = measurables.map { it.measure(Constraints.fixed(w, h)) }
        layout(w * n, h) {
            if (selectedIndex in options.indices) placeables[0].place((pos * w).roundToInt(), 0)
            for (i in 1 until placeables.size) placeables[i].place((i - 1) * w, 0)
        }
    }
}

private val SEGMENT_PADDING = 2.dp
private val SEGMENT_RADIUS = 6.dp
