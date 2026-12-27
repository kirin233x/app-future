package com.carai.app.uikit.motion

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import com.carai.app.uikit.components.LocalTabActive
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.layout.wrapContentWidth
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.GraphicsLayerScope
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.unit.Dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.lifecycle.MemoryLevel
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.MotionCurve
import com.carai.app.uikit.util.rememberNativeMotion
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * 系统执行的无限循环：[layer] 描述起点（0f）和终点（1f），中间由系统插值，共享层零开销。每轮从起点重新开始，
 * 所以要让起点和终点看起来一样（波浪平移一个周期、扩散到完全透明）。
 *
 * App 在后台、所在 Tab 没选中、内存紧张、减弱动效时自动停（显示起点）；回来后重新开始。
 * ```
 * NativeLoop(1600, layer = { t -> scaleX = 1 + t; scaleY = 1 + t; alpha = 0.4f * (1 - t) }) { Ring() }
 * ```
 */
@Composable
fun NativeLoop(
    durationMs: Int,
    modifier: Modifier = Modifier,
    running: Boolean = true,
    delayMs: Int = 0,
    curve: MotionCurve = MotionCurve.Linear,
    layer: GraphicsLayerScope.(t: Float) -> Unit,
    content: @Composable () -> Unit,
) {
    val foreground by Kit.core.lifecycle.foreground.collectAsState()
    val memory by Kit.core.memory.level.collectAsState()
    val active = running && foreground && memory == MemoryLevel.NORMAL && LocalTabActive.current.value && !AppMotion.reduced
    // 停止 = 换一个新节点：三端对「取消循环动画」的处理不一致，移除节点最可靠
    key(active) {
        var on by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { if (active) { withFrameNanos { }; withFrameNanos { }; on = true } }
        val spec = remember(durationMs, delayMs, curve) { curve.withDuration(durationMs).delayed(delayMs).looping() }
        val end = on
        Box(modifier.then(rememberNativeMotion(end, spec)).graphicsLayer { layer(if (end) 1f else 0f) }) { content() }
    }
}

/** 扩散光圈：搜索蓝牙钥匙、寻车、正在下发指令。[content] 放中间的图标 */
@Composable
fun PulseRings(modifier: Modifier = Modifier, running: Boolean = true, size: Dp = 72.dp, color: Color = AppColors.brand, rings: Int = 2, content: @Composable () -> Unit = {}) {
    Box(modifier.size(size * 2), contentAlignment = Alignment.Center) {
        if (running && !AppMotion.reduced) repeat(rings) { i ->
            NativeLoop(PULSE_MS, delayMs = i * PULSE_MS / rings, curve = MotionCurve.Smooth, layer = { t ->
                scaleX = 1f + t; scaleY = 1f + t
                // 还没轮到的光圈藏在内容后面；终点完全透明
                alpha = if (t == 0f) 0.36f else 0f
            }) { Box(Modifier.size(size).background(color, CircleShape)) }
        }
        content()
    }
}

private const val PULSE_MS = 2000

/**
 * 液面波浪：充电进度、油量、水位。铺满 [modifier] 的大小，形状由外层裁剪。
 * @param progress 0..1 液面高度，变化时平滑升降
 * @param running 是否流动（充电中流动，停充静止）
 */
@Composable
fun WaveFill(progress: Float, modifier: Modifier = Modifier, running: Boolean = true, color: Color = AppColors.success) {
    val level = progress.coerceIn(0f, 1f)
    BoxWithConstraints(modifier.clipToBounds()) {
        val w = maxWidth
        Box(Modifier.fillMaxSize().then(rememberNativeMotion(level, MotionCurve.Smooth.withDuration(900))).graphicsLayer { translationY = size.height * (1f - level) }) {
            Wave(w, 3200, 0.5f, color.copy(alpha = 0.35f), running)
            Wave(w, 2200, 0f, color.copy(alpha = 0.75f), running)
        }
    }
}

/** 画两个周期宽，平移一个周期后与起点重合 */
@Composable
private fun Wave(width: Dp, durationMs: Int, phase: Float, color: Color, running: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
        NativeLoop(durationMs, Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(width * 2).fillMaxHeight(), running, layer = { t -> translationX = -size.width / 2 * t }) {
            Canvas(Modifier.fillMaxSize()) {
                val amp = 5.dp.toPx()
                val path = Path().apply {
                    moveTo(0f, size.height)
                    val steps = 48
                    for (i in 0..steps) {
                        val x = size.width * i / steps
                        lineTo(x, amp + amp * sin((i * 2f / steps + phase) * 2f * PI.toFloat()))
                    }
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(path, color)
            }
        }
    }
}
