package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.PathEffect
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

private val Hairline = 0.5.dp

/**
 * 横向分割线。列表里用 [CellGroup] 会自动加线，不用手写。
 * @param indent 左侧缩进，和文字左边缘对齐
 * @param dashed 虚线（票据、行程）
 * @param text 线中间的文字（「或」「以下是历史消息」）
 */
@Composable
fun AppDivider(modifier: Modifier = Modifier, indent: Dp = 0.dp, endIndent: Dp = 0.dp, dashed: Boolean = false, text: String? = null, color: Color = AppColors.divider) {
    val m = modifier.fillMaxWidth().padding(start = indent, end = endIndent)
    if (text == null) {
        DividerLine(m, dashed, color)
        return
    }
    Row(m, verticalAlignment = Alignment.CenterVertically) {
        DividerLine(Modifier.weight(1f), dashed, color)
        Text(text, Modifier.padding(horizontal = AppDimens.space3), color = AppColors.textSecondary, fontSize = AppFonts.caption, maxLines = 1)
        DividerLine(Modifier.weight(1f), dashed, color)
    }
}

/** 竖向分割线，放在 Row 里分隔同一行的内容 */
@Composable
fun VerticalDivider(modifier: Modifier = Modifier, height: Dp = 12.dp, color: Color = AppColors.divider) {
    Box(modifier.width(Hairline).height(height).background(color))
}

@Composable
private fun DividerLine(modifier: Modifier, dashed: Boolean, color: Color) {
    if (!dashed) {
        Box(modifier.height(Hairline).background(color))
        return
    }
    Canvas(modifier.height(1.dp)) {
        val y = size.height / 2
        drawLine(color, Offset(0f, y), Offset(size.width, y), size.height, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
    }
}
