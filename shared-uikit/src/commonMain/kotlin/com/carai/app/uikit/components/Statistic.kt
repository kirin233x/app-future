package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.util.Formats
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animate
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.text.SpanStyle
import com.tencent.kuikly.compose.ui.text.buildAnnotatedString
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.withStyle
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/**
 * 数字滚动：首次显示从 0 滚到 [value]，之后从当前值滚到新值。返回每一帧的显示值。
 */
@Composable
fun rememberRollingNumber(value: Double, animated: Boolean = true, durationMs: Int = 800): Double {
    var shown by remember { mutableStateOf(if (animated) 0.0 else value) }
    LaunchedEffect(value, animated) {
        val from = shown
        if (!animated || from == value) { shown = value; return@LaunchedEffect }
        animate(0f, 1f, animationSpec = tween(durationMs, easing = AppMotion.enter)) { f, _ -> shown = from + (value - from) * f }
        shown = value
    }
    return shown
}

/** 数值趋势：正数上升、负数下降 */
@Immutable
data class Trend(val text: String, val up: Boolean, val good: Boolean = up)

/**
 * 统计数值：大数字 + 单位 + 标签，数字变化时滚动。多个并排用 [StatisticRow]。
 * @param decimals 小数位；数字带千分位
 * @param trend 环比变化，如 `Trend("3.2%", up = true)`
 * ```
 * Statistic("本月里程", 1286.0, unit = "km")
 * ```
 */
@Composable
fun Statistic(
    label: String,
    value: Double?,
    modifier: Modifier = Modifier,
    unit: String = "",
    prefix: String = "",
    decimals: Int = 0,
    trend: Trend? = null,
    color: Color = AppColors.textPrimary,
    size: TextUnit = AppFonts.display * 0.86f,
    align: Alignment.Horizontal = Alignment.Start,
    animated: Boolean = true,
) {
    val shown = rememberRollingNumber(value ?: 0.0, animated)
    val affix = SpanStyle(fontSize = size * 0.5f, fontWeight = FontWeight.Normal, color = AppColors.textSecondary)
    val content = buildAnnotatedString {
        if (prefix.isNotEmpty()) withStyle(affix) { append(prefix) }
        withStyle(SpanStyle(fontSize = size, fontWeight = FontWeight.Bold)) { append(if (value == null) "--" else Formats.number(shown, decimals)) }
        if (unit.isNotEmpty()) withStyle(affix) { append(" $unit") }
    }
    Column(modifier, horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(content, color = color, fontSize = size, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
            Text(label, color = AppColors.textSecondary, fontSize = AppFonts.caption, maxLines = 1)
            if (trend != null) TrendText(trend)
        }
    }
}

/** 涨跌：箭头 + 百分比。[Trend.good] 决定颜色（能耗下降是好事，用绿色） */
@Composable
fun TrendText(trend: Trend, modifier: Modifier = Modifier) {
    val color = if (trend.good) AppColors.success else AppColors.danger
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(8.dp, 6.dp)) {
            val tip = if (trend.up) 0f else size.height
            val base = size.height - tip
            val path = Path().apply { moveTo(size.width / 2, tip); lineTo(size.width, base); lineTo(0f, base); close() }
            drawPath(path, color)
        }
        Text(trend.text, Modifier.padding(start = 3.dp), color = color, fontSize = AppFonts.caption, maxLines = 1)
    }
}

/** 等分排列的统计数值，中间有竖线。内容用 [Statistic]，在 [content] 里按下标给出 */
@Composable
fun StatisticRow(count: Int, modifier: Modifier = Modifier, divider: Boolean = true, content: @Composable (index: Int) -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            if (i > 0 && divider) VerticalDivider(height = 28.dp)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { content(i) }
        }
    }
}
