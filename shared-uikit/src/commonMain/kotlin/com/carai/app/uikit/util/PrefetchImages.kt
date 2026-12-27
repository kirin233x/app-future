package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.carai.app.core.perf.ImagePrefetch
import com.carai.app.uikit.components.LocalTabActive
import com.carai.app.uikit.components.MIN_ALPHA
import com.carai.app.uikit.page.Kit
import com.tencent.kuikly.compose.coil3.AsyncImagePainter
import com.tencent.kuikly.compose.coil3.rememberAsyncImagePainter
import com.tencent.kuikly.compose.foundation.Image
import com.tencent.kuikly.compose.foundation.layout.requiredSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.layout
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 往下滑时提前下载下一屏的封面，由 `PagingStaggeredGrid(cover = ..)` 使用。往回滑、停在别的 Tab、打开了别的页面时取消。
 * 下载靠一个看不见的小图片控件：原图进了三端的磁盘缓存，轮到它显示时不用再等网络。
 * @param owner 换账号、换数据源时要换一个，旧的随之取消
 * @param visible 正在显示的第一项和最后一项在 [covers] 里的下标
 */
@Composable
internal fun PrefetchImages(owner: Any, covers: () -> List<String?>, visible: () -> IntRange) {
    val prefetch = Kit.core.imagePrefetch
    val currentCovers by rememberUpdatedState(covers)
    val currentVisible by rememberUpdatedState(visible)
    val active = LocalTabActive.current.value && rememberPageVisible()
    LaunchedEffect(owner, active) {
        if (!active) { prefetch.want(owner, emptyList()); return@LaunchedEffect }
        // 列表第一次排版时只知道一两项，等首屏的图片都开始加载
        repeat(3) { withFrameNanos { } }
        var last = -1
        snapshotFlow { currentVisible() to currentCovers() }.collect { (range, list) ->
            val back = range.last < last
            last = range.last
            val screen = (range.last - range.first + 1).coerceIn(0, MAX_AHEAD)
            prefetch.want(owner, if (back || range.isEmpty()) emptyList() else list.drop(range.last + 1).take(screen).filterNotNull())
        }
    }
    DisposableEffect(owner) { onDispose { prefetch.want(owner, emptyList()) } }
    val running by prefetch.running.collectAsState()
    running.forEach { if (it.owner == owner) key(it.url) { Download(it, prefetch) } }
}

@Composable
private fun Download(item: ImagePrefetch.Item, prefetch: ImagePrefetch) {
    val painter = rememberAsyncImagePainter(item.url, onState = { state ->
        when (state) {
            is AsyncImagePainter.State.Success -> prefetch.done(item, ok = true)
            is AsyncImagePainter.State.Error -> prefetch.done(item, ok = false)
            else -> Unit
        }
    })
    // 不占位置：外层报告 0 大小，里面仍是 1 dp，大小为 0 的图片不会加载
    val hidden = Modifier.layout { measurable, _ -> measurable.measure(Constraints()).let { p -> layout(0, 0) { p.place(0, 0) } } }
    Image(painter, null, hidden.then(rememberDecodeSize(1)).requiredSize(1.dp).graphicsLayer { alpha = MIN_ALPHA })
}

private const val MAX_AHEAD = 8
