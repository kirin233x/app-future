package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.animation.core.LinearEasing
import com.tencent.kuikly.compose.animation.core.RepeatMode
import com.tencent.kuikly.compose.animation.core.animateFloat
import com.tencent.kuikly.compose.animation.core.infiniteRepeatable
import com.tencent.kuikly.compose.animation.core.rememberInfiniteTransition
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

/** 旋转圆环（通用加载）：弧线一边转一边伸缩 */
@Composable
fun LoadingSpinner(modifier: Modifier = Modifier, size: Dp = 24.dp, color: Color = AppColors.brand, strokeWidth: Dp = size / 10) {
    val t = rememberLoop(1100)
    Canvas(modifier.size(size)) {
        val stroke = strokeWidth.toPx()
        val f = t()
        val stretch = sin(f * PI.toFloat())
        drawArc(
            color, -90f + 360f * f * 2 - 20f * stretch, 60f + 210f * stretch, false,
            Offset(stroke / 2, stroke / 2), Size(this.size.width - stroke, this.size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

/** 三个点依次起伏（对方正在输入、按钮内加载） */
@Composable
fun LoadingDots(modifier: Modifier = Modifier, dotSize: Dp = 6.dp, color: Color = AppColors.brand) {
    val t = rememberLoop(1000)
    Canvas(modifier.size(dotSize * 5, dotSize * 2.4f)) {
        val r = dotSize.toPx() / 2
        for (i in 0..2) {
            val wave = wave(t(), i * 0.16f)
            drawCircle(color.copy(alpha = 0.35f + 0.65f * wave), r, Offset(r + i * r * 4, size.height - r - wave * (size.height - r * 2)))
        }
    }
}

/** 音浪条（语音识别、正在播放） */
@Composable
fun LoadingBars(modifier: Modifier = Modifier, height: Dp = 20.dp, bars: Int = 4, color: Color = AppColors.brand) {
    val t = rememberLoop(900)
    val barWidth = height * 0.15f
    Canvas(modifier.size(barWidth * (bars * 2 - 1), height)) {
        val w = barWidth.toPx()
        for (i in 0 until bars) {
            val h = (size.height - w) * (0.25f + 0.75f * wave(t(), i * 0.17f))
            val x = w / 2 + i * w * 2
            drawLine(color, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), w, StrokeCap.Round)
        }
    }
}

/** 0..1 循环的时间轴，只在绘制时读取 */
@Composable
private fun rememberLoop(durationMs: Int): () -> Float {
    val state = rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(durationMs, easing = LinearEasing), RepeatMode.Restart))
    return { state.value }
}

private fun wave(t: Float, delay: Float): Float = (1f + sin((t - delay) * 2 * PI.toFloat())) / 2
