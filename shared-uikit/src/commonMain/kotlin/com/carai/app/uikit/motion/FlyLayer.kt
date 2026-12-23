package com.carai.app.uikit.motion

import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.withFrameNanos
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.layout.onGloballyPositioned
import com.tencent.kuikly.compose.ui.layout.positionInRoot
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.IntOffset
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** 飞入动画的控制器，见 [FlyLayer] */
class FlyState internal constructor() {
    internal class Flight(val id: Int, val from: Offset, val to: Offset, val size: Dp, val content: @Composable () -> Unit, val done: CompletableDeferred<Unit>)

    internal val flights = mutableStateListOf<Flight>()
    internal var origin = Offset.Zero
    private val anchors = HashMap<Any, Offset>()
    private var next = 0

    /** 标记一个位置（中心点），起点和终点都要标 */
    fun anchor(key: Any): Modifier = Modifier.onGloballyPositioned { c ->
        val p = c.positionInRoot()
        anchors[key] = Offset(p.x + c.size.width / 2f, p.y + c.size.height / 2f)
    }

    /** 从 [from] 沿抛物线飞到 [to]，落地后返回（这时再给购物车数字加一、让图标弹一下）。锚点不存在时直接返回 */
    suspend fun fly(from: Any, to: Any, size: Dp = 40.dp, content: @Composable () -> Unit) {
        val a = anchors[from]
        val b = anchors[to]
        if (a == null || b == null || AppMotion.reduced) return
        val flight = Flight(next++, a - origin, b - origin, size, content, CompletableDeferred())
        flights += flight
        try { flight.done.await() } finally { flights -= flight }
    }
}

@Composable
fun rememberFlyState(): FlyState = remember { FlyState() }

/**
 * 「加入购物车」飞入层，放在页面最外层 Box 的最后：
 * ```
 * val fly = rememberFlyState()
 * Box {
 *     Image(Modifier.then(fly.anchor("p1"))); CartIcon(Modifier.then(fly.anchor("cart")))
 *     FlyLayer(fly)
 * }
 * scope.launch { fly.fly("p1", "cart") { AppImage(url) }; count++ }
 * ```
 */
@Composable
fun FlyLayer(state: FlyState, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().onGloballyPositioned { state.origin = it.positionInRoot() }) {
        state.flights.forEach { f -> key(f.id) { Flying(f) } }
    }
}

/** 横向匀速、纵向加速，合起来是抛物线。两个方向各由一层执行，都是系统动画 */
@Composable
private fun Flying(f: FlyState.Flight) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }; withFrameNanos { }
        started = true
        delay(FLY_MS + 40L)
        f.done.complete(Unit)
    }
    val go = started
    val d = f.to - f.from
    Box(Modifier.offset { val half = f.size.toPx() / 2; IntOffset((f.from.x - half).roundToInt(), (f.from.y - half).roundToInt()) }) {
        Box(rememberNativeMotion(go, MotionCurve.Linear.withDuration(FLY_MS)).graphicsLayer { translationX = if (go) d.x else 0f }) {
            Box(
                Modifier.size(f.size).then(rememberNativeMotion(go, Arc))
                    .graphicsLayer { translationY = if (go) d.y else 0f; val s = if (go) 0.3f else 1f; scaleX = s; scaleY = s },
            ) { f.content() }
        }
    }
}

private const val FLY_MS = 520
/** 起步先向上抬一点再落下 */
private val Arc = MotionCurve(FLY_MS, 0.35f, -0.35f, 0.8f, 0.6f)
