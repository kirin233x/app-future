package com.carai.app.uikit.components.graphics

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.core.util.ChartScale
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.StrokeJoin
import com.tencent.kuikly.compose.ui.graphics.drawscope.DrawScope
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.max

/**
 * 折线图 / 面积图：能耗、续航等随时间变化的数据。点按或横向拖动查看数值。
 * ```
 * LineChart(listOf("周一", "周二", "周三"), listOf(ChartSeries("能耗", listOf(15.2, 14.1, 16.8))), unit = " kWh")
 * LineChart(days, listOf(thisWeek, lastWeek), area = true)
 * ```
 * @param area 折线下方加淡色填充；同时强制纵轴从 0 开始
 * @param includeZero 纵轴是否从 0 开始；只关心波动（如胎压）时可以关掉
 * @param unit 浮层里跟在数值后面的单位
 */
@Composable
fun LineChart(
    labels: List<String>,
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    area: Boolean = false,
    includeZero: Boolean = true,
    unit: String = "",
    emptyText: String = UiStrings.current.noData,
) {
    val scale = remember(series, area, includeZero) { ChartScale.of(series.flatMap { it.values }.filterNotNull(), includeZero = includeZero || area) }
    val colors = series.colors()
    val surface = AppColors.cardBg
    CategoryChart(labels, series, scale, colors, height, modifier, unit, emptyText, crosshair = true) { g, selected, progress ->
        val base = if (scale.min <= 0 && scale.max >= 0) g.zeroY else g.size.height
        fun point(i: Int, v: Double) = Offset(g.x(i), base + (g.y(v) - base) * progress)
        series.forEachIndexed { k, s ->
            segments(s.values).forEach { seg ->
                val pts = seg.map { (i, v) -> point(i, v) }
                if (area && pts.size > 1) {
                    val fill = Path().apply {
                        moveTo(pts.first().x, base)
                        pts.forEach { lineTo(it.x, it.y) }
                        lineTo(pts.last().x, base)
                        close()
                    }
                    drawPath(fill, Brush.verticalGradient(listOf(colors[k].copy(alpha = 0.18f), colors[k].copy(alpha = 0.02f)), pts.minOf { it.y }, max(base, pts.minOf { it.y } + 1)))
                }
                if (pts.size > 1) {
                    val line = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(line, colors[k], style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else dot(pts[0], colors[k], surface) // 前后都没有数据的孤立点，不画圆点就看不见
            }
        }
        // 圆点最后画，盖在所有线上面
        series.forEachIndexed { k, s ->
            val i = selected ?: s.values.indexOfLast { it != null }
            s.values.getOrNull(i)?.let { dot(point(i, it), colors[k], surface) }
        }
    }
}

/** 按 null 断开成若干段 */
private fun segments(values: List<Double?>): List<List<Pair<Int, Double>>> {
    val out = ArrayList<MutableList<Pair<Int, Double>>>()
    var open = false
    values.forEachIndexed { i, v ->
        if (v == null) { open = false; return@forEachIndexed }
        if (!open) { out += ArrayList<Pair<Int, Double>>(); open = true }
        out.last() += i to v
    }
    return out
}

/** 数据点带一圈底色描边，与折线、其他系列交叠时仍然清楚 */
private fun DrawScope.dot(center: Offset, color: Color, surface: Color) {
    drawCircle(surface, 6.dp.toPx(), center)
    drawCircle(color, 4.dp.toPx(), center)
}
