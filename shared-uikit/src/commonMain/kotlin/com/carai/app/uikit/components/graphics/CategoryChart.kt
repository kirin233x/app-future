package com.carai.app.uikit.components.graphics

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.util.ChartScale
import com.carai.app.core.util.format
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.gestures.detectHorizontalDragGestures
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.drawscope.DrawScope
import com.tencent.kuikly.compose.ui.graphics.drawscope.translate
import com.tencent.kuikly.compose.ui.input.pointer.PointerInputScope
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** 画布比绘图区四周大一圈，落在边界上的圆点和线帽才不会被裁掉一半 */
private val BLEED = 8.dp

/** 绘图区里一次绘制需要的几何信息，单位像素 */
internal class PlotGeometry(val count: Int, val size: Size, private val scale: ChartScale) {
    val band: Float = size.width / count
    val zeroY: Float = y(0.0)
    fun x(index: Int): Float = band * (index + 0.5f)
    fun y(value: Double): Float = size.height * (1 - scale.fraction(value))
}

/**
 * 横轴是类目（日期、里程段）的图表骨架：图例、纵轴刻度、网格、横轴文字、点按 / 横向拖动选中与浮层。
 * 折线图和柱状图只负责画自己的图形，交互与坐标轴写在这里，保证表现一致。
 */
@Composable
internal fun CategoryChart(
    labels: List<String>,
    series: List<ChartSeries>,
    scale: ChartScale,
    colors: List<Color>,
    height: Dp,
    modifier: Modifier,
    unit: String,
    emptyText: String,
    crosshair: Boolean,
    draw: DrawScope.(PlotGeometry, selected: Int?, progress: Float) -> Unit,
) {
    if (labels.isEmpty() || series.all { s -> s.values.all { it == null } }) {
        ChartEmpty(emptyText, modifier.fillMaxWidth().height(height))
        return
    }
    val progress by rememberChartProgress()
    var selected by remember(labels.size) { mutableStateOf<Int?>(null) }
    LaunchedEffect(selected) {
        if (selected != null) { delay(4000); selected = null }
    }
    val grid = AppColors.divider
    val axis = AppColors.disabled
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        if (series.size > 1) ChartLegend(series.map { it.name }, colors)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // 每个横轴文字至少留 40dp，放不下就隔几个显示一个
            val slots = max(1, ((maxWidth.value - 32) / 40).toInt())
            val stride = (labels.size + slots - 1) / slots
            val tickStyle = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary)
            ChartLayout(
                height = height,
                count = labels.size,
                yFractions = scale.ticks.map { scale.fraction(it) },
                stride = stride,
                selected = selected,
                yLabels = { scale.ticks.forEach { Text(scale.label(it), style = tickStyle, maxLines = 1) } },
                xLabels = {
                    for (i in labels.indices step stride) {
                        Text(labels[i], style = if (i == selected) tickStyle.copy(color = AppColors.textPrimary) else tickStyle, maxLines = 1)
                    }
                },
                plot = {
                    Canvas(
                        Modifier.fillMaxSize()
                            .pointerInput(labels.size) {
                                detectTapGestures { p ->
                                    val i = indexAt(p.x, size.width, labels.size)
                                    selected = if (selected == i) null else i
                                }
                            }
                            .pointerInput(labels.size) {
                                // 只接管横向拖动，纵向仍然滚动页面
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    selected = indexAt(change.position.x, size.width, labels.size)
                                }
                            },
                    ) {
                        val bleed = BLEED.toPx()
                        val g = PlotGeometry(labels.size, Size(size.width - bleed * 2, size.height - bleed * 2), scale)
                        translate(bleed, bleed) {
                            scale.ticks.forEach { t ->
                                val y = g.y(t)
                                drawLine(if (t == 0.0) axis else grid, Offset(0f, y), Offset(g.size.width, y), 1f)
                            }
                            val s = selected
                            if (s != null && crosshair) drawLine(axis, Offset(g.x(s), 0f), Offset(g.x(s), g.size.height), 1.dp.toPx())
                            draw(g, s, progress)
                        }
                    }
                },
                tooltip = {
                    selected?.let { i ->
                        ChartTooltip(labels[i], series.mapIndexed { k, s ->
                            val v = s.values.getOrNull(i)
                            Triple(colors[k], if (series.size > 1) s.name else "", if (v == null) UiStrings.now.noValue else formatValue(v) + unit)
                        })
                    }
                },
            )
        }
    }
}

private fun PointerInputScope.indexAt(x: Float, width: Int, count: Int): Int {
    val bleed = BLEED.toPx()
    return ((x - bleed) / (width - bleed * 2) * count).toInt().coerceIn(0, count - 1)
}

/** 数值最多两位小数，去掉末尾的 0 */
internal fun formatValue(v: Double): String = v.format(2).trimEnd('0').trimEnd('.')

/** 纵轴文字宽度由内容决定，绘图区占满剩余宽度；横轴文字对准各自类目中心，首尾不超出边界 */
@Composable
private fun ChartLayout(
    height: Dp,
    count: Int,
    yFractions: List<Float>,
    stride: Int,
    selected: Int?,
    yLabels: @Composable () -> Unit,
    xLabels: @Composable () -> Unit,
    plot: @Composable () -> Unit,
    tooltip: @Composable () -> Unit,
) {
    Layout(contents = listOf(yLabels, xLabels, plot, tooltip), modifier = Modifier.fillMaxWidth()) { (ys, xs, plots, tips), constraints ->
        val loose = Constraints()
        val yp = ys.map { it.measure(loose) }
        val xp = xs.map { it.measure(loose) }
        val tp = tips.map { it.measure(loose) }
        val gap = 8.dp.roundToPx()
        val axisW = (yp.maxOfOrNull { it.width } ?: 0) + gap
        val labelH = xp.maxOfOrNull { it.height } ?: 0
        // 最上面的刻度文字有一半在绘图区之外
        val top = (yp.firstOrNull()?.height ?: 0) / 2
        val plotW = max(1, constraints.maxWidth - axisW)
        val plotH = max(1, height.roundToPx() - labelH - gap - top)
        val bleed = BLEED.roundToPx()
        val pp = plots.map { it.measure(Constraints.fixed(plotW + bleed * 2, plotH + bleed * 2)) }
        val band = plotW.toFloat() / count
        layout(constraints.maxWidth, height.roundToPx()) {
            yp.forEachIndexed { i, p -> p.place(axisW - gap - p.width, top + (plotH * (1 - yFractions[i])).roundToInt() - p.height / 2) }
            pp.forEach { it.place(axisW - bleed, top - bleed) }
            xp.forEachIndexed { i, p ->
                val center = axisW + band * (i * stride + 0.5f)
                p.place((center - p.width / 2f).roundToInt().coerceIn(0, max(0, constraints.maxWidth - p.width)), top + plotH + gap)
            }
            tp.forEach { p ->
                val x = axisW + band * ((selected ?: 0) + 0.5f)
                // 默认放在右侧，放不下换到左侧，不盖住选中的位置
                val left = if (x + gap + p.width <= constraints.maxWidth) x + gap else x - gap - p.width
                p.place(left.roundToInt().coerceIn(0, max(0, constraints.maxWidth - p.width)), top)
            }
        }
    }
}
