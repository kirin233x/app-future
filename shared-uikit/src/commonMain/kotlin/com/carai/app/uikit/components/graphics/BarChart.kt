package com.carai.app.uikit.components.graphics

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.core.util.ChartScale
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.drawscope.DrawScope
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 柱状图：各时段的用量对比。多个系列默认并排，[stacked] = true 时堆叠（看合计）。
 * ```
 * BarChart(listOf("1月", "2月", "3月"), listOf(ChartSeries("里程", listOf(820.0, 640.0, 910.0))), unit = " km")
 * BarChart(months, listOf(homeCharge, fastCharge), stacked = true)
 * ```
 * 负值（如能量回收）向下画；堆叠只适合全为非负的数据。
 */
@Composable
fun BarChart(
    labels: List<String>,
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    stacked: Boolean = false,
    unit: String = "",
    emptyText: String = UiStrings.current.noData,
) {
    val scale = remember(series, labels.size, stacked) {
        ChartScale.of(
            if (stacked) labels.indices.map { i -> series.sumOf { max(0.0, it.values.getOrNull(i) ?: 0.0) } }
            else series.flatMap { it.values }.filterNotNull(),
        )
    }
    val colors = series.colors()
    CategoryChart(labels, series, scale, colors, height, modifier, unit, emptyText, crosshair = false) { g, selected, progress ->
        val gap = 2.dp.toPx()
        val radius = 4.dp.toPx()
        val columns = if (stacked) 1 else series.size
        // 柱宽不超过 24dp，类目少时留白而不是把柱子撑宽
        val width = min(24.dp.toPx(), (g.band * 0.64f - gap * (columns - 1)) / columns).coerceAtLeast(1f)
        val group = width * columns + gap * (columns - 1)
        labels.indices.forEach { i ->
            val left = g.x(i) - group / 2
            val fade = if (selected == null || selected == i) 1f else 0.32f
            if (stacked) {
                var sum = 0.0
                val top = series.indexOfLast { (it.values.getOrNull(i) ?: 0.0) > 0 }
                series.forEachIndexed { k, s ->
                    val v = max(0.0, s.values.getOrNull(i) ?: 0.0)
                    if (v == 0.0) return@forEachIndexed
                    val y0 = g.zeroY + (g.y(sum) - g.zeroY) * progress
                    sum += v
                    val y1 = g.zeroY + (g.y(sum) - g.zeroY) * progress
                    // 段与段之间留 2dp 底色，不靠描边分隔
                    val bottom = if (y0 < g.zeroY) y0 - gap else y0
                    if (bottom > y1) bar(left, y1, width, bottom - y1, if (k == top) radius else 0f, up = true, colors[k].copy(alpha = fade))
                }
            } else {
                series.forEachIndexed { k, s ->
                    val v = s.values.getOrNull(i) ?: return@forEachIndexed
                    val y = g.zeroY + (g.y(v) - g.zeroY) * progress
                    bar(left + k * (width + gap), min(y, g.zeroY), width, abs(y - g.zeroY), radius, up = v >= 0, colors[k].copy(alpha = fade))
                }
            }
        }
    }
}

/** 只有数据端是圆角，贴着基线的一端保持直角 */
private fun DrawScope.bar(x: Float, y: Float, w: Float, h: Float, radius: Float, up: Boolean, color: Color) {
    if (h <= 0f) return
    val r = min(radius, min(w / 2, h))
    val end = if (up) y else y + h
    val base = if (up) y + h else y
    val d = if (up) r else -r
    drawPath(Path().apply {
        moveTo(x, base)
        lineTo(x, end + d)
        quadraticBezierTo(x, end, x + r, end)
        lineTo(x + w - r, end)
        quadraticBezierTo(x + w, end, x + w, end + d)
        lineTo(x + w, base)
        close()
    }, color)
}
