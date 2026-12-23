package com.carai.app.uikit.components.graphics

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.StrokeJoin
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** 雷达图的一个维度，[max] 是该维度的满分 */
@Immutable
data class RadarAxis(val label: String, val max: Double = 100.0)

/**
 * 雷达图：3–8 个维度的综合评价（驾驶评分、车型对比）。点某个维度查看各系列数值。最多 3 个系列，再多会糊成一团。
 * ```
 * RadarChart(listOf(RadarAxis("平稳"), RadarAxis("节能"), RadarAxis("安全")), listOf(ChartSeries("本周", listOf(82.0, 74.0, 91.0))))
 * ```
 */
@Composable
fun RadarChart(
    axes: List<RadarAxis>,
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    size: Dp = 240.dp,
    emptyText: String = UiStrings.current.noData,
) {
    if (axes.size < 3 || series.all { s -> s.values.all { it == null } }) {
        ChartEmpty(emptyText, modifier.fillMaxWidth().height(size))
        return
    }
    val shown = series.take(3)
    val colors = shown.colors()
    val progress by rememberChartProgress()
    var selected by remember(axes) { mutableStateOf<Int?>(null) }
    val grid = AppColors.disabled.copy(alpha = 0.5f)
    val surface = AppColors.cardBg
    fun direction(i: Int): Offset {
        val a = 2 * PI * i / axes.size - PI / 2
        return Offset(cos(a).toFloat(), sin(a).toFloat())
    }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        Layout(
            modifier = Modifier.width(size),
            content = {
                Canvas(
                    Modifier.fillMaxSize().pointerInput(axes) {
                        detectTapGestures { p ->
                            val angle = (atan2(p.y - this.size.height / 2f, p.x - this.size.width / 2f) + PI / 2 + 2 * PI) % (2 * PI)
                            val i = (angle / (2 * PI) * axes.size).roundToInt() % axes.size
                            selected = if (selected == i) null else i
                        }
                    },
                ) {
                    val c = Offset(this.size.width / 2, this.size.height / 2)
                    val r = this.size.minDimension / 2 * RADIUS
                    fun ring(fraction: (Int) -> Float) = Path().apply {
                        axes.indices.forEach { i ->
                            val p = c + direction(i) * (r * fraction(i))
                            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                        }
                        close()
                    }
                    for (level in 1..4) drawPath(ring { level / 4f }, grid, style = Stroke(1.dp.toPx()))
                    axes.indices.forEach { i -> drawLine(grid, c, c + direction(i) * r, if (i == selected) 2.dp.toPx() else 1.dp.toPx()) }
                    shown.forEachIndexed { k, s ->
                        fun value(i: Int) = ((s.values.getOrNull(i) ?: 0.0) / axes[i].max).coerceIn(0.0, 1.0).toFloat() * progress
                        val shape = ring(::value)
                        drawPath(shape, colors[k].copy(alpha = 0.12f))
                        drawPath(shape, colors[k], style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
                        selected?.let { i ->
                            val p = c + direction(i) * (r * value(i))
                            drawCircle(surface, 6.dp.toPx(), p)
                            drawCircle(colors[k], 4.dp.toPx(), p)
                        }
                    }
                }
                axes.forEachIndexed { i, a ->
                    Text(a.label, style = TextStyle(
                        fontSize = AppFonts.caption,
                        color = if (i == selected) AppColors.textPrimary else AppColors.textSecondary,
                        fontWeight = if (i == selected) FontWeight.Medium else FontWeight.Normal,
                    ))
                }
            },
        ) { measurables, constraints ->
            val w = constraints.maxWidth
            val plot = measurables[0].measure(Constraints.fixed(w, w))
            val texts = measurables.drop(1).map { it.measure(Constraints()) }
            // 奇数边形上下不对称，按实际占用的高度收紧，否则下方会空一块
            val dist = w / 2f * RADIUS + 8.dp.toPx()
            val extents = texts.mapIndexed { i, t -> direction(i).y * (dist + t.height / 2f) to t.height / 2f }
            val top = extents.maxOf { (y, half) -> half - y }
            val bottom = extents.maxOf { (y, half) -> y + half }
            layout(w, (top + bottom).roundToInt()) {
                val centerY = top
                plot.place(0, (centerY - w / 2f).roundToInt())
                texts.forEachIndexed { i, t ->
                    val d = direction(i)
                    // 文字按方向外扩半个自身尺寸，离图形的距离看起来才一致
                    t.place((w / 2f + d.x * (dist + t.width / 2f) - t.width / 2f).roundToInt(), (centerY + d.y * (dist + t.height / 2f) - t.height / 2f).roundToInt())
                }
            }
        }
        val i = selected
        ChartLegend(
            shown.map { s -> if (i == null) s.name else "${s.name} ${axes[i].label} ${s.values.getOrNull(i)?.let(::formatValue) ?: UiStrings.now.noValue}" },
            colors,
        )
    }
}

/** 图形半径占一半边长的比例，剩余留给维度文字 */
private const val RADIUS = 0.72f
