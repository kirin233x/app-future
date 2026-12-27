package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import com.carai.app.core.paging.AppendStatus
import com.carai.app.core.paging.Paginator
import com.carai.app.core.recent.ListAnchor
import com.carai.app.uikit.page.Kit
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

/**
 * App 被系统回收后能恢复的一个选择（筛选、频道），[key] 全局唯一。只放不敏感的短文本；取出来的值可能已经失效，用之前要检查。
 * ```
 * var category by rememberRestored("mall.category")
 * ```
 */
@Composable
fun rememberRestored(key: String): MutableState<String?> {
    val restore = Kit.core.restore
    val state = remember(key) { mutableStateOf(restore.take(key)) }
    LaunchedEffect(state) { snapshotFlow { state.value }.collect { restore.put(key, it) } }
    return state
}

/** 列表组件交出来的位置：[first] 是最上面一项的下标（表头不算，停在表头时小于 0） */
internal class ScrollPosition(val first: () -> Int, val offset: () -> Int, val scrolling: () -> Boolean, val scrollTo: suspend (index: Int, offset: Int) -> Unit)

/** 恢复并记录分页列表的位置，由 `PagingList` / `PagingStaggeredGrid` 的 restoreKey 使用 */
@Composable
internal fun <T> RestoreScroll(restoreKey: String, paginator: Paginator<T>, idOf: (T) -> Any, position: ScrollPosition) {
    LaunchedEffect(restoreKey, paginator) {
        val restore = Kit.core.restore
        restore.take(restoreKey)?.let(ListAnchor::decode)?.let { goTo(it, paginator, idOf, position) }
        snapshotFlow { if (position.scrolling()) null else position.first() to position.offset() }.collect { at ->
            if (at == null) return@collect
            val ids = paginator.state.value.items.map { idOf(it).toString() }
            // 停在最上面不用记
            val anchor = if (at.first < 0 || at == 0 to 0) null else ListAnchor.of(ids, at.first, at.second)
            if (ids.isNotEmpty()) restore.put(restoreKey, anchor?.encode())
        }
    }
}

/** 不在第一页时接着往下加载，最多 [MAX_PAGES] 页；用户自己开始滑了就不再动它 */
private suspend fun <T> goTo(anchor: ListAnchor, paginator: Paginator<T>, idOf: (T) -> Any, position: ScrollPosition) {
    fun ids() = paginator.state.value.items.map { idOf(it).toString() }
    paginator.state.first { it.loaded || it.isInitialError }
    var pages = 0
    while (!anchor.passed(ids()) && pages++ < MAX_PAGES) {
        paginator.loadMore()
        val s = paginator.state.filter { it.append != AppendStatus.LOADING && !it.refreshing }.first()
        if (s.append != AppendStatus.IDLE) break
    }
    val (index, offset) = anchor.locate(ids()) ?: return
    if (position.scrolling() || position.first() > 0) return
    position.scrollTo(index, offset)
}

private const val MAX_PAGES = 5
