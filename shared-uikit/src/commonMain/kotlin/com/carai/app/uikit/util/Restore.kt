package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.carai.app.core.paging.ListAnchor
import com.carai.app.core.paging.Paginator
import com.carai.app.core.paging.comeBack
import com.carai.app.uikit.page.Kit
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

/**
 * 列表组件交出来的位置：[first] 是最上面一项的下标（表头不算，停在表头时小于 0），[offset] 是它滑出去的像素，
 * [height] 是正显示着的第几项有多高，没显示时为 0
 */
internal class ScrollPosition(val first: () -> Int, val offset: () -> Int, val height: (index: Int) -> Int, val scrolling: () -> Boolean, val scrollTo: suspend (index: Int, offset: Int) -> Unit)

/**
 * 恢复并记录分页列表的位置，由 `PagingList` / `PagingStaggeredGrid` 的 restoreKey 使用。
 * - App 被系统回收后再打开、页面被系统重建：从 `core.restore` 取，只给一次；
 * - 页面还在，只是换了一种排版显示同一个 [paginator]：从 [Paginator.anchor] 取。重新打开页面时 [paginator] 是新的，从头开始；
 * - 折叠屏展开、改列数时列表组件没有换，位置由它自己保持，不经过这里。
 */
@Composable
internal fun <T> RestoreScroll(restoreKey: String, paginator: Paginator<T>, idOf: (T) -> Any, position: ScrollPosition) {
    val place = remember(restoreKey, paginator) { ReadingPlace(restoreKey, paginator, idOf) }
    // 列表组件每次重组都会给一个新的，内容相同
    val at by rememberUpdatedState(position)
    LaunchedEffect(place) {
        place.comeBack(at)
        snapshotFlow { if (at.scrolling()) null else at.first() to at.offset() }.collect { if (it != null) place.record(at) }
    }
    // 滑到一半就换了排版：最后停在哪里还没记
    DisposableEffect(place) { onDispose { place.record(at, save = false) } }
}

private class ReadingPlace<T>(private val restoreKey: String, private val paginator: Paginator<T>, private val idOf: (T) -> Any) {
    private val restore = Kit.core.restore

    /** 还没回到原来的地方，现在的位置不能当成用户在看的 */
    private var returning = true

    /** [save] = false：只留给换上来的列表，不存。这时可能是换了账号，不能存到别人名下 */
    fun record(at: ScrollPosition, save: Boolean = true) {
        if (returning) return
        val index = at.first()
        val offset = at.offset()
        // 停在最上面不用记，刚打开还没有内容时也是：要把上一次打开时记的清掉
        val anchor = if (index < 0 || index == 0 && offset == 0) null
        else ListAnchor.of(paginator.state.value.items.map { idOf(it).toString() }, index, offset, at.height(index)) ?: return
        paginator.anchor = anchor
        if (save) restore.put(restoreKey, anchor?.encode())
    }

    suspend fun comeBack(at: ScrollPosition) {
        val target = restore.take(restoreKey)?.let(ListAnchor::decode) ?: paginator.anchor
        if (target != null) {
            paginator.anchor = target
            var moving = false
            paginator.comeBack(target, idOf, touched = { snapshotFlow { at.scrolling() }.first { it && !moving } }) { index, offset ->
                moving = true
                at.scrollTo(index, 0)
                // 换了排版后同一项的高度不一样，量过才知道要滑出多少
                if (offset > 0) at.scrollTo(index, target.offsetFor(at.height(index)))
                moving = false
            }
        }
        returning = false
    }
}
