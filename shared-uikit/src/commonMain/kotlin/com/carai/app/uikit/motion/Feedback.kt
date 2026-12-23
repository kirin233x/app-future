package com.carai.app.uikit.motion

import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.requiredSize
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.StrokeJoin
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.unit.Dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.MotionCurve
import com.carai.app.uikit.util.rememberNativeMotion
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 点赞 / 收藏图标：选中时弹一下并迸出小圆点。只在用户操作后播放，列表滚动复用时不会误播。
 * 点击由外层处理：`Row(Modifier.throttleClick { onLike() }) { BurstIcon(liked); Text(count) }`
 */
@Composable
fun BurstIcon(active: Boolean, modifier: Modifier = Modifier, icon: IconData = AppIcons.HEART, size: Dp = AppDimens.iconS, activeColor: Color = AppColors.danger, color: Color = AppColors.textSecondary) {
    var last by remember { mutableStateOf(active) }
    var shrunk by remember { mutableStateOf(false) }
    val small = shrunk
    val burst = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (active == last) return@LaunchedEffect
        last = active
        if (!active || AppMotion.reduced) return@LaunchedEffect
        shrunk = true
        kotlinx.coroutines.delay(90)
        shrunk = false
        burst.snapTo(0f)
        burst.animateTo(1f, tween(380, easing = AppMotion.enter))
        burst.snapTo(0f)
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        val t = burst.value
        // 迸发的圆点画在图标外圈，不占布局
        if (t > 0f) Canvas(Modifier.requiredSize(size * 2.6f)) {
            for (i in 0 until 7) {
                val a = i * 2 * PI.toFloat() / 7 - PI.toFloat() / 2
                val r = this.size.width / 2 * (0.45f + 0.5f * t)
                drawCircle(activeColor.copy(alpha = 1f - t), 1.8.dp.toPx() * (1f - t * 0.5f), Offset(center.x + cos(a) * r, center.y + sin(a) * r))
            }
        }
        Box(rememberNativeMotion(small, if (small) MotionCurve.Quick else MotionCurve.Bouncy).graphicsLayer { val s = if (small) 0.6f else 1f; scaleX = s; scaleY = s }) {
            AppIcon(icon, size = size, tint = if (active) activeColor else color, filled = active)
        }
    }
}

/** 出错抖动，见 [rememberShake] */
class ShakeState internal constructor() {
    internal val offset = Animatable(0f)
    val modifier: Modifier = Modifier.graphicsLayer { translationX = offset.value.dp.toPx() }

    /** 左右抖三下，幅度递减。配合 vibrate(HapticType.ERROR) 使用 */
    suspend fun shake() {
        if (AppMotion.reduced) return
        for (x in listOf(-9f, 8f, -6f, 4f, 0f)) offset.animateTo(x, tween(60))
    }
}

/**
 * 输入错误时让输入框 / 表单抖一下：
 * `val shake = rememberShake(); Column(shake.modifier) { … }; scope.launch { shake.shake() }`
 */
@Composable
fun rememberShake(): ShakeState = remember { ShakeState() }

/** 画出来的成功 / 失败标记：先画圆，再画对勾或叉。用于支付成功、绑车完成、指令下发结果 */
@Composable
fun ResultMark(success: Boolean, modifier: Modifier = Modifier, size: Dp = 72.dp, color: Color = if (success) AppColors.success else AppColors.danger) {
    val progress = remember(success) { Animatable(if (AppMotion.reduced) 1f else 0f) }
    LaunchedEffect(success) { progress.animateTo(1f, tween(620, easing = AppMotion.standard)) }
    Canvas(modifier.size(size)) {
        val t = progress.value
        val w = this.size.width
        val stroke = Stroke(w * 0.07f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val inset = w * 0.05f
        drawCircle(color.copy(alpha = 0.12f * t))
        val ring = (t / 0.6f).coerceAtMost(1f)
        drawArc(color, -90f, 360f * ring, false, Offset(inset, inset), com.tencent.kuikly.compose.ui.geometry.Size(w - inset * 2, w - inset * 2), style = stroke)
        val mark = ((t - 0.55f) / 0.45f).coerceIn(0f, 1f)
        if (mark <= 0f) return@Canvas
        val lines = if (success) listOf(listOf(0.29f to 0.52f, 0.44f to 0.66f, 0.72f to 0.37f))
        else listOf(listOf(0.35f to 0.35f, 0.65f to 0.65f), listOf(0.65f to 0.35f, 0.35f to 0.65f))
        lines.forEach { drawPath(partial(it.map { (x, y) -> Offset(x * w, y * w) }, mark), color, style = stroke) }
    }
}

/** 折线的前 [t] 部分 */
private fun partial(points: List<Offset>, t: Float): Path = Path().apply {
    val lengths = points.zipWithNext { a, b -> (b - a).getDistance() }
    var left = lengths.sum() * t
    moveTo(points[0].x, points[0].y)
    lengths.forEachIndexed { i, len ->
        if (left <= 0f) return@apply
        val f = (left / len).coerceAtMost(1f)
        val p = points[i] + (points[i + 1] - points[i]) * f
        lineTo(p.x, p.y)
        left -= len
    }
}
