package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.animation.core.LinearEasing
import com.tencent.kuikly.compose.animation.core.animateFloat
import com.tencent.kuikly.compose.animation.core.infiniteRepeatable
import com.tencent.kuikly.compose.animation.core.rememberInfiniteTransition
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.unit.Dp

/**
 * 转圈。图形只画一次，靠旋转外层动起来（旋转直接加在 Canvas 上，Kuikly 会每帧重发全部绘制指令）。
 * ```
 * AppSpinner(size = AppDimens.iconS, color = Color.White)
 * ```
 */
@Composable
fun AppSpinner(modifier: Modifier = Modifier, size: Dp = AppDimens.iconL, color: Color = AppColors.brand) {
    val angle by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(ROTATION_MILLIS, easing = LinearEasing)))
    Box(modifier.size(size).graphicsLayer { rotationZ = angle }) { Canvas(Modifier.fillMaxSize()) {
        val stroke = this.size.minDimension * STROKE_RATIO
        val topLeft = Offset(stroke / 2, stroke / 2)
        val arc = Size(this.size.width - stroke, this.size.height - stroke)
        drawArc(color.copy(alpha = color.alpha * TRACK_ALPHA), 0f, 360f, false, topLeft, arc, style = Stroke(stroke))
        drawArc(color, -90f, 100f, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
    } }
}

private const val ROTATION_MILLIS = 900
private const val STROKE_RATIO = 0.11f
private const val TRACK_ALPHA = 0.2f
