package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.CornerRadius
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 进度动画：首次从 0 长到目标值，之后从当前值过渡。只在绘制时读取，不触发重组 */
@Composable
internal fun rememberProgress(progress: Float, animated: Boolean): () -> Float {
    val target = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
    val anim = remember { Animatable(if (animated) 0f else target) }
    LaunchedEffect(target, animated) {
        if (animated) anim.animateTo(target, tween(600, easing = AppMotion.enter)) else anim.snapTo(target)
    }
    return { anim.value }
}

/**
 * 线形进度条（[progress] 0..1），变化时平滑过渡。
 * @param brush 渐变填充，优先于 [color]
 * @param label 右侧文字，如 "72%"；数字宽度变化不会让进度条抖动
 */
@Composable
fun ProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    color: Color = AppColors.brand,
    trackColor: Color = AppColors.divider,
    brush: Brush? = null,
    label: String? = null,
    animated: Boolean = true,
) {
    val p = rememberProgress(progress, animated)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).height(height)) {
            val r = size.height / 2
            val start = Offset(r, r)
            val length = size.width - r * 2
            drawLine(trackColor, start, Offset(r + length, r), size.height, StrokeCap.Round)
            val value = p()
            if (value > 0f) {
                val end = Offset(r + length * value, r)
                // 水平线的包围盒高度为 0，渐变画不出来，改画圆角矩形
                if (brush != null) drawRoundRect(brush, Offset.Zero, Size(end.x + r, size.height), CornerRadius(r, r)) else drawLine(color, start, end, size.height, StrokeCap.Round)
            }
        }
        if (label != null) Text(label, Modifier.width(44.dp), color = AppColors.textSecondary, fontSize = AppFonts.caption, textAlign = TextAlign.End, maxLines = 1)
    }
}

/**
 * 环形进度（电量、充电进度、续航占比）。中间放任意内容。
 * @param sweep 圆环总角度（360 = 整圆；270 = 缺口在下方）
 * @param brush 渐变描边，优先于 [color]
 */
@Composable
fun RingProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    strokeWidth: Dp = 10.dp,
    color: Color = AppColors.brand,
    trackColor: Color = AppColors.divider,
    sweep: Float = 360f,
    brush: Brush? = null,
    animated: Boolean = true,
    content: @Composable () -> Unit = {},
) {
    val p = rememberProgress(progress, animated)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            // 整圆从 12 点方向开始，带缺口的从左下角开始
            val start = if (sweep >= 360f) -90f else 90f + (360f - sweep) / 2
            val stroke = strokeWidth.toPx()
            val inset = Offset(stroke / 2, stroke / 2)
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            val style = Stroke(stroke, cap = StrokeCap.Round)
            drawArc(trackColor, start, sweep, false, inset, arcSize, style = style)
            val value = p()
            if (value > 0f) {
                if (brush != null) drawArc(brush, start, sweep * value, false, inset, arcSize, style = style)
                else drawArc(color, start, sweep * value, false, inset, arcSize, style = style)
            }
        }
        content()
    }
}

/**
 * 仪表盘（车速、能耗、健康分）：240° 刻度环 + 指示点，中间放数值。
 * @param ticks 主刻度间隔数
 */
@Composable
fun GaugeProgress(
    value: Float,
    modifier: Modifier = Modifier,
    min: Float = 0f,
    max: Float = 100f,
    size: Dp = 180.dp,
    strokeWidth: Dp = 10.dp,
    ticks: Int = 10,
    color: Color = AppColors.brand,
    brush: Brush? = null,
    content: @Composable () -> Unit = {},
) {
    val p = rememberProgress(if (max > min) (value - min) / (max - min) else 0f, animated = true)
    val track = AppColors.divider
    val tickColor = AppColors.disabled
    val knob = AppColors.cardBg
    // 240° 弧下方是空的：高度裁到弧底，内容仍以圆心居中
    Box(modifier.size(size, size * 0.8f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val start = 150f
            val sweep = 240f
            val stroke = strokeWidth.toPx()
            val inset = Offset(stroke / 2, stroke / 2)
            val arcSize = Size(this.size.width - stroke, this.size.width - stroke)
            val style = Stroke(stroke, cap = StrokeCap.Round)
            val center = Offset(this.size.width / 2, this.size.width / 2)
            val radius = arcSize.width / 2
            fun at(angle: Float, r: Float): Offset {
                val rad = angle * PI.toFloat() / 180f
                return Offset(center.x + r * cos(rad), center.y + r * sin(rad))
            }
            drawArc(track, start, sweep, false, inset, arcSize, style = style)
            for (i in 0..ticks) {
                val a = start + sweep * i / ticks
                drawLine(tickColor, at(a, radius - stroke * 1.2f), at(a, radius - stroke * 1.2f - 5.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round)
            }
            val v = p()
            if (v > 0f) {
                if (brush != null) drawArc(brush, start, sweep * v, false, inset, arcSize, style = style)
                else drawArc(color, start, sweep * v, false, inset, arcSize, style = style)
            }
            drawCircle(knob, stroke * 0.28f, at(start + sweep * v, radius))
        }
        Box(Modifier.padding(top = size * 0.2f)) { content() }
    }
}
