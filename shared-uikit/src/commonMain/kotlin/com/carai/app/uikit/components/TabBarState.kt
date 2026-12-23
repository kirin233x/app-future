package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.foundation.lazy.grid.LazyGridState
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import com.tencent.kuikly.compose.ui.platform.LocalDensity

/** 悬浮 TabBar 的收起状态：上滑浏览时收成小胶囊，下滑或回到顶部时展开。[collapsible] = false 固定展开 */
@Stable
class TabBarState(val collapsible: Boolean = true) {
    var collapsed by mutableStateOf(false)
        private set
    private var travel = 0f

    fun expand() { travel = 0f; collapsed = false }

    fun collapse() { travel = 0f; if (collapsible) collapsed = true }

    /** [deltaDp] > 0 向下浏览。同方向累计超过阈值才切换，手指来回抖动不会闪 */
    internal fun onScroll(deltaDp: Float, atTop: Boolean) {
        if (atTop) { expand(); return }
        if (deltaDp == 0f) return
        travel = if ((travel > 0) == (deltaDp > 0)) travel + deltaDp else deltaDp
        if (travel > COLLAPSE_AFTER && !collapsed) collapse() else if (travel < -EXPAND_AFTER && collapsed) expand()
    }

    private companion object {
        const val COLLAPSE_AFTER = 32f
        const val EXPAND_AFTER = 16f
    }
}

@Composable
fun rememberTabBarState(collapsible: Boolean = true): TabBarState = remember(collapsible) { TabBarState(collapsible) }

/** [TabScaffold] 提供给各 Tab；不在 TabScaffold 里时为 null */
val LocalTabBarState = staticCompositionLocalOf<TabBarState?> { null }

/** 让列表滚动驱动 TabBar 收起 / 展开，写在列表旁边即可：`TabBarScrollEffect(listState)`。不在 [TabScaffold] 里时什么都不做 */
@Composable
fun TabBarScrollEffect(list: LazyListState, bar: TabBarState? = LocalTabBarState.current) =
    FollowScroll(list, bar) { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }

@Composable
fun TabBarScrollEffect(grid: LazyGridState, bar: TabBarState? = LocalTabBarState.current) =
    FollowScroll(grid, bar) { grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset }

@Composable
fun TabBarScrollEffect(grid: LazyStaggeredGridState, bar: TabBarState? = LocalTabBarState.current) =
    FollowScroll(grid, bar) { grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset }

@Composable
private fun FollowScroll(key: Any, bar: TabBarState?, position: () -> Pair<Int, Int>) {
    if (bar == null || !bar.collapsible) return
    val density = LocalDensity.current.density
    LaunchedEffect(key, bar) {
        var last = position()
        snapshotFlow { position() }.collect { now ->
            // 只需要方向和大致距离：跨过一项时按固定距离算，不必知道每项高度
            val delta = if (now.first != last.first) (now.first - last.first).coerceIn(-1, 1) * CROSS_ITEM else (now.second - last.second) / density
            last = now
            bar.onScroll(delta, atTop = now.first == 0 && now.second / density < 8f)
        }
    }
}

private const val CROSS_ITEM = 12f
