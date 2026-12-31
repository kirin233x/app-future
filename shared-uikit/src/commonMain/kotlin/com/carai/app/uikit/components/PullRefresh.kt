package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.carai.app.core.i18n.i18n
import com.carai.app.core.platform.HapticType
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.extension.contentOffset
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.shadow
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * 给纵向列表 [list] 加下拉刷新。[RefreshList] 和 [PagingList] 已经带了，一般不直接用。
 *
 * 只看内容被拉下来多少：拉过 [TRIGGER] 就刷新，不用松手。内容自然弹回去，不停在半路，只有一个小圆片留在顶上转。
 * 不用 Kuikly 自带的刷新头：手指按在横滑容器（海报、横向列表）上时它不会触发；刷新很快返回时，它会先弹回、再拉下、又弹回。
 */
@Composable
internal fun PullRefreshBox(list: LazyListState, refreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier, topInset: Dp, content: @Composable () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf(0) }
    val refresh by rememberUpdatedState(onRefresh)
    val loading by rememberUpdatedState(refreshing)
    LaunchedEffect(list) {
        var armed = true
        var began: TimeSource.Monotonic.ValueTimeMark? = null
        snapshotFlow { -list.contentOffset }.collect { pulled ->
            if (pulled <= 0) { armed = true; began = null; return@collect }
            val start = began ?: TimeSource.Monotonic.markNow().also { began = it }
            // 用力一甩滑到顶也会冲过头，但一闪而过，不是用户在拉
            if (armed && !busy && pulled >= TRIGGER && start.elapsedNow() >= FLING) {
                armed = false
                busy = true
                asked++
            }
        }
    }
    LaunchedEffect(asked) {
        if (asked == 0) return@LaunchedEffect
        Kit.core.system.vibrate(HapticType.LIGHT)
        refresh()
        // 数据回来得再快也转一小会儿，不一闪而过
        delay(MIN_BUSY_MS)
        snapshotFlow { loading }.first { !it }
        busy = false
    }
    Box(modifier.fillMaxSize()) {
        content()
        val busyShown by animateFloatAsState(if (busy) 1f else 0f, tween(AppMotion.NORMAL))
        val pulling by remember(list) { derivedStateOf { list.contentOffset < 0 } }
        if (pulling || busyShown > 0f) {
            val progress = { (-list.contentOffset / TRIGGER.toFloat()).coerceIn(0f, 1f) }
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = topInset).graphicsLayer {
                    val shown = maxOf(busyShown, progress())
                    alpha = (shown * 1.6f - 0.3f).coerceIn(0f, 1f)
                    translationY = (shown * 20 - 8).dp.toPx()
                    scaleX = 0.6f + 0.4f * shown
                    scaleY = scaleX
                },
            ) { RefreshIndicator(progress, busy) }
        }
    }
}

/** 小圆片里的细圆环：拉的时候跟着画，刷新时转。[progress] 0..1 */
@Composable
fun RefreshIndicator(progress: () -> Float, refreshing: Boolean, modifier: Modifier = Modifier) {
    val color = AppColors.textPrimary
    val track = AppColors.track
    Box(
        modifier.then(if (refreshing) Modifier.a11y(i18n("ui_refreshing")) else Modifier).size(36.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(AppColors.floatBg),
        contentAlignment = Alignment.Center,
    ) {
        if (refreshing) LoadingSpinner(size = 18.dp, color = color, strokeWidth = 2.dp)
        else Canvas(Modifier.size(18.dp)) {
            val stroke = 2.dp.toPx()
            val at = Offset(stroke / 2, stroke / 2)
            val ring = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, at, ring, style = Stroke(stroke))
            drawArc(color, -90f, 330f * progress(), false, at, ring, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}

/** 内容拉下来多少 dp 就刷新。手指大约要走两倍的距离 */
private const val TRIGGER = 60
private const val MIN_BUSY_MS = 700L
private val FLING = 120.milliseconds
