package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.gestures.detectDragGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.layout.onSizeChanged
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.IntOffset
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.zIndex
import kotlin.math.roundToInt

/**
 * 拖拽排序（首页卡片顺序、常用功能管理）。按住手柄拖动，其他项实时让位，松手后回调一次 [onMove]。
 * 不是懒加载，适合 ≤ 30 项；放在可滚动页面里时只有手柄响应拖动，不影响滚动。
 * @param onMove 从 from 移到 to，数据侧用 `list.moved(from, to)`
 * @param item handle 加在拖动手柄上；dragging 时可以改变外观
 * ```
 * ReorderableColumn(items, { it.id }, { from, to -> items = items.moved(from, to) }) { it, handle, _ ->
 *     ListItem(it.name, trailing = { AppIcon(AppIcons.MENU, handle) })
 * }
 * ```
 */
@Composable
fun <T> ReorderableColumn(
    items: List<T>,
    key: (T) -> Any,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 0.dp,
    item: @Composable (item: T, handle: Modifier, dragging: Boolean) -> Unit,
) {
    val state = remember { ReorderState() }
    state.spacing = with(LocalDensity.current) { spacing.toPx() }
    val move by rememberUpdatedState(onMove)
    val keys = items.map(key)
    state.keys = keys
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
        items.forEachIndexed { index, data ->
            val k = keys[index]
            key(k) {
                val dragging = state.draggingKey == k
                val shift by animateFloatAsState(state.shiftFor(index), if (state.draggingKey == null) tween(0) else tween(AppMotion.NORMAL, easing = AppMotion.standard))
                val lift by animateFloatAsState(if (dragging) 1f else 0f, tween(AppMotion.FAST))
                val handle = Modifier.pointerInput(k) {
                    detectDragGestures(
                        onDragStart = { state.start(k) },
                        onDragEnd = { state.finish { from, to -> move(from, to) } },
                        onDragCancel = { state.cancel() },
                    ) { change, amount ->
                        change.consume()
                        state.dragBy(amount.y)
                    }
                }
                Box(
                    Modifier.zIndex(if (dragging) 1f else 0f).onSizeChanged { state.heights[k] = it.height }
                        .offset { IntOffset(0, (if (dragging) state.offset else shift).roundToInt()) }
                        .graphicsLayer { scaleX = 1f + 0.02f * lift; scaleY = 1f + 0.02f * lift },
                ) { item(data, handle, dragging) }
            }
        }
    }
}

@Stable
private class ReorderState {
    var draggingKey by mutableStateOf<Any?>(null)
    var offset by mutableFloatStateOf(0f)
    var target by mutableIntStateOf(-1)
    var spacing = 0f
    var keys: List<Any> = emptyList()
    val heights = mutableMapOf<Any, Int>()

    private val from get() = keys.indexOf(draggingKey)
    private fun span(index: Int) = (heights[keys[index]] ?: 0) + spacing

    fun start(key: Any) { draggingKey = key; offset = 0f; target = keys.indexOf(key) }

    fun dragBy(delta: Float) {
        val start = from
        if (start < 0) return
        offset += delta
        // 越过相邻项一半高度就换位
        var index = start
        var edge = 0f
        if (offset > 0) while (index < keys.lastIndex && offset > edge + span(index + 1) / 2) { edge += span(index + 1); index++ }
        else while (index > 0 && -offset > edge + span(index - 1) / 2) { edge += span(index - 1); index-- }
        target = index
    }

    /** 被拖动项经过的项整体让出一个身位 */
    fun shiftFor(index: Int): Float {
        val start = from
        if (start < 0) return 0f
        return when (index) {
            in (start + 1)..target -> -span(start)
            in target until start -> span(start)
            else -> 0f
        }
    }

    fun finish(onMove: (Int, Int) -> Unit) {
        val start = from
        val end = target
        cancel()
        if (start >= 0 && end >= 0 && start != end) onMove(start, end)
    }

    fun cancel() { draggingKey = null; offset = 0f; target = -1 }
}
