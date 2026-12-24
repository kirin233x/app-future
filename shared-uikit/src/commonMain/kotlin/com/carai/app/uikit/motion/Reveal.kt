package com.carai.app.uikit.motion

import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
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

/** 从哪里进来 */
enum class RevealFrom(internal val dx: Float, internal val dy: Float, internal val scale: Float) {
    BOTTOM(0f, 24f, 1f), TOP(0f, -24f, 1f), START(-24f, 0f, 1f), END(24f, 0f, 1f), SCALE(0f, 0f, 0.9f), FADE(0f, 0f, 1f)
}

/**
 * 一组依次入场的内容共用一个：第一屏播完后，之后滚动出来的项直接显示，不会边滚边播。
 */
class RevealGroup internal constructor() {
    internal var finished by mutableStateOf(false)
}

@Composable
fun rememberRevealGroup(): RevealGroup {
    val group = remember { RevealGroup() }
    LaunchedEffect(group) { delay(REVEAL_WINDOW_MS); group.finished = true }
    return group
}

/**
 * 入场动画：首次出现时淡入并轻微位移。系统执行，列表滑动时不掉帧。
 * ```
 * val group = rememberRevealGroup()
 * itemsIndexed(list) { i, item -> Reveal(index = i, group = group) { Card(item) } }
 * ```
 * @param index 组内序号，越靠后越晚出现；第 8 项起不再增加延迟，整体不超过半秒
 * @param visible 改成 false 播退场（内容仍占位）；需要连同占位一起移除时用 AnimatedVisibility
 */
@Composable
fun Reveal(
    modifier: Modifier = Modifier,
    index: Int = 0,
    visible: Boolean = true,
    from: RevealFrom = RevealFrom.BOTTOM,
    group: RevealGroup? = null,
    curve: MotionCurve = MotionCurve.Smooth,
    content: @Composable () -> Unit,
) {
    // 减弱动效或首屏已播完：直接是终态
    val skip = remember { AppMotion.reduced || group?.finished == true }
    var shown by remember { mutableStateOf(skip && visible) }
    LaunchedEffect(visible) {
        // 先把起始状态画出来，下一帧再切到终态，否则系统没有起点
        if (visible && !shown) { withFrameNanos { }; withFrameNanos { } }
        shown = visible
    }
    val end = shown
    val step = remember(index, curve) { curve.delayed(index.coerceIn(0, 8) * STAGGER_MS) }
    // 外层只管位置，动画放里层：长列表滚动时 Kuikly 会整体平移列表项的坐标，动画开着的节点会把它当成位移动画，最后停在屏幕外
    Box(modifier, propagateMinConstraints = true) {
        Box(
            rememberNativeMotion(end, if (end) step else MotionCurve.Quick).graphicsLayer {
                alpha = if (end) 1f else 0f
                translationX = if (end) 0f else from.dx.dp.toPx()
                translationY = if (end) 0f else from.dy.dp.toPx()
                scaleX = if (end) 1f else from.scale
                scaleY = if (end) 1f else from.scale
            },
            propagateMinConstraints = true,
        ) { content() }
    }
}

private const val STAGGER_MS = 40
private const val REVEAL_WINDOW_MS = 700L

/**
 * 内容切换：旧内容淡出、新内容从 [forward] 方向滑入，两者短暂重叠。用于步骤、筛选结果、登录方式切换。
 * ```
 * ContentSwitch(step, forward = step > last) { StepContent(it) }
 * ```
 * 高度由新内容决定，不做高度动画。
 */
@Composable
fun <T : Any> ContentSwitch(target: T, modifier: Modifier = Modifier, forward: Boolean = true, content: @Composable (T) -> Unit) {
    var leaving by remember { mutableStateOf<T?>(null) }
    var current by remember { mutableStateOf(target) }
    val initial = remember { target }
    if (target != current) { leaving = current; current = target }
    LaunchedEffect(current) { delay(AppMotion.FAST.toLong()); leaving = null }
    Box(modifier) {
        leaving?.let { old ->
            if (old != current) key(old) {
                var out by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { out = true }
                val gone = out
                Box(Modifier.matchParentSize()) { Box(rememberNativeMotion(gone, MotionCurve.Quick).graphicsLayer { alpha = if (gone) 0f else 1f }) { content(old) } }
            }
        }
        key(current) {
            if (current == initial && leaving == null) Reveal(from = RevealFrom.FADE) { content(current) }
            else Reveal(from = if (forward) RevealFrom.END else RevealFrom.START) { content(current) }
        }
    }
}
