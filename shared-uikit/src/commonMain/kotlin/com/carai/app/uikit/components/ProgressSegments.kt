package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.carai.app.core.util.Formats
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 分段进度（多步任务、故事进度、密码强度）：[total] 段里点亮前 [current] 段。
 * [current] 可以是小数，2.5 表示第 3 段走了一半。
 */
@Composable
fun SegmentedProgress(current: Float, total: Int, modifier: Modifier = Modifier, height: Dp = 4.dp, gap: Dp = 4.dp, color: Color = AppColors.brand, trackColor: Color = AppColors.divider) {
    if (total <= 0) return
    val p = rememberProgress(current / total, animated = true)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val w = (size.width - gap.toPx() * (total - 1)) / total
        val r = size.height / 2
        val filled = p() * total
        for (i in 0 until total) {
            val x = i * (w + gap.toPx())
            drawLine(trackColor, Offset(x + r, r), Offset(x + w - r, r), size.height, StrokeCap.Round)
            val part = (filled - i).coerceIn(0f, 1f)
            if (part > 0f) drawLine(color, Offset(x + r, r), Offset(x + r + (w - r * 2) * part, r), size.height, StrokeCap.Round)
        }
    }
}

/** 占比条的一段 */
@Immutable
data class ProportionPart(val label: String, val value: Float, val color: Color)

/** 占比条（存储空间、能耗构成）：各段按比例排开，下方图例 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProportionBar(parts: List<ProportionPart>, modifier: Modifier = Modifier, height: Dp = 10.dp, showLegend: Boolean = true) {
    val sum = parts.sumOf { it.value.toDouble() }.toFloat()
    if (sum <= 0f) return
    val grow = rememberProgress(1f, animated = true)
    val track = AppColors.divider
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        Canvas(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2))) {
            drawRect(track)
            val gap = 2.dp.toPx()
            var x = 0f
            val visible = parts.filter { it.value > 0f }
            visible.forEachIndexed { i, part ->
                val w = size.width * (part.value / sum) * grow()
                drawRect(part.color, Offset(x, 0f), Size((if (i < visible.lastIndex) w - gap else w).coerceAtLeast(1f), size.height))
                x += w
            }
        }
        if (showLegend) FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space4), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
            parts.forEach { part ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(part.color))
                    Text("${part.label} ${Formats.percent((part.value / sum).toDouble())}", Modifier.padding(start = 6.dp), color = AppColors.textSecondary, fontSize = AppFonts.caption)
                }
            }
        }
    }
}
