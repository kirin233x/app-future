package com.carai.app.uikit.components.graphics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 环形图的一块 */
@Immutable
data class ChartSlice(val label: String, val value: Double, val color: Color? = null)

private const val MAX_SLICES = 6
private const val STACK_SCALE = 1.1f

/**
 * 环形图：看各部分占比（能耗构成、充电方式）。右侧列出名称、数值与百分比，点一项可高亮。
 * 超过 6 项时把最小的几项合并为「其他」；只有两三项且很接近时，用柱状图更容易比较。
 * ```
 * DonutChart(listOf(ChartSlice("行驶", 78.0), ChartSlice("空调", 14.0), ChartSlice("其他", 8.0)), unit = " kWh", centerLabel = "总能耗")
 * ```
 * @param centerLabel 圆环中间合计数字下方的说明
 */
@Composable
fun DonutChart(
    slices: List<ChartSlice>,
    modifier: Modifier = Modifier,
    size: Dp = 144.dp,
    thickness: Dp = 18.dp,
    unit: String = "",
    centerLabel: String = i18n("ui_total"),
    emptyText: String = i18n("ui_no_data"),
) {
    val items = remember(slices) { fold(slices.filter { it.value > 0 }) }
    val total = items.sumOf { it.value }
    if (total <= 0) {
        ChartEmpty(emptyText, modifier.fillMaxWidth().height(size))
        return
    }
    val palette = ChartColors.series
    val other = ChartColors.other
    val colors = items.mapIndexed { i, s -> s.color ?: if (s.label == OTHER) other else palette[i % palette.size] }
    val progress by rememberChartProgress()
    var selected by remember(items) { mutableStateOf<Int?>(null) }
    val current = selected?.let { items.getOrNull(it) }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space5)) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(items) {
                    detectTapGestures { p ->
                        val dx = p.x - this.size.width / 2f
                        val dy = p.y - this.size.height / 2f
                        val angle = (atan2(dy, dx) * 180 / PI + 450) % 360
                        var acc = 0.0
                        val hit = items.indexOfFirst { acc += it.value / total * 360; angle < acc }
                        // 点中间的空白处取消选中
                        selected = if (hypot(dx, dy) < this.size.width / 4f || hit < 0 || hit == selected) null else hit
                    }
                },
            ) {
                val stroke = thickness.toPx()
                val r = (this.size.minDimension - stroke) / 2
                val gap = if (items.size > 1) (2.dp.toPx() / r * 180 / PI).toFloat() else 0f
                var start = -90f
                items.forEachIndexed { i, s ->
                    val sweep = (s.value / total * 360).toFloat() * progress
                    // 太小的一块也至少露出一点，不然看起来像没有这一项
                    val visible = max(sweep - gap, 0.8f)
                    drawArc(
                        colors[i].copy(alpha = if (selected == null || selected == i) 1f else 0.32f),
                        start + gap / 2, min(visible, 359.9f), false,
                        topLeft = Offset(stroke / 2, stroke / 2), size = Size(r * 2, r * 2), style = Stroke(stroke),
                    )
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatValue(current?.value ?: total), style = TextStyle(fontSize = AppFonts.title * 1.2f, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
                Text((current?.label ?: centerLabel), style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary), maxLines = 1)
            }
        }
        // 大字号下一行放不下名称、数值和占比，名称会被省略到看不懂，数值改到第二行
        val stacked = AppFonts.scale > STACK_SCALE
        Column(Modifier.weight(1f)) {
            items.forEachIndexed { i, s ->
                Row(
                    Modifier.fillMaxWidth().a11y(selected = selected == i).clickable(role = Role.Button) { selected = if (selected == i) null else i }.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.space2),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors[i]))
                    val number = @Composable {
                        Text(formatValue(s.value) + unit, maxLines = 1, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textPrimary, fontWeight = if (selected == i) FontWeight.Bold else FontWeight.Normal))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(s.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textBody))
                        if (stacked) number()
                    }
                    if (!stacked) number()
                    Text("${(s.value / total * 100).roundToInt()}%", Modifier.width(34.dp * AppFonts.scale), style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary, textAlign = TextAlign.End))
                }
            }
        }
    }
}

private val OTHER: String get() = i18n("ui_other")

private fun fold(slices: List<ChartSlice>): List<ChartSlice> {
    if (slices.size <= MAX_SLICES) return slices
    // 保留最大的几项并维持原顺序，颜色才不会随数值变化而跳动
    val keep = slices.filter { it.label != OTHER }.sortedByDescending { it.value }.take(MAX_SLICES - 1).toSet()
    return slices.filter { it in keep } + ChartSlice(OTHER, slices.filter { it !in keep }.sumOf { it.value })
}
