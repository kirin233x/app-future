package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.carai.app.core.tracker.ExposureRule
import com.carai.app.core.tracker.ExposureTracker
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.LocalTabActive
import com.carai.app.uikit.components.overlay.LocalOverlayStack
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.layout.LayoutCoordinates
import com.tencent.kuikly.compose.ui.layout.boundsInRoot
import com.tencent.kuikly.compose.ui.layout.findRootCoordinates
import com.tencent.kuikly.compose.ui.layout.onGloballyPositioned
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 内容曝光：露出够多、停留够久才算，每个内容 id 算一次，凑一批再给出。
 * ```
 * val exposure = rememberExposure(feed) { ids -> graph.core.tracker.exposure("post", mapOf("ids" to ids.joinToString(","))) }
 * PostCard(post, Modifier.exposure(exposure, post.id))
 * ```
 * 切到后台、被新页面盖住、切走 Tab、有弹窗 / 面板 / 大图 / 加载遮罩时暂停，回来重新计时。
 * 识别不了：页面里自己叠上去的悬浮按钮、系统弹窗（权限、分享面板）、分屏时别的 App、画中画。
 * @param key 变了就重新开始算（换账号、换数据源）
 * @param onSeen 每次看够都马上回调，不等凑批，看过的再看到也算；实验曝光用它，报的才是看到时显示的那个方案
 * @param enabled 页面自己知道内容被挡住时传 false
 */
@Composable
fun rememberExposure(key: Any? = Unit, rule: ExposureRule = ExposureRule(), enabled: Boolean = true, onSeen: ((id: String) -> Unit)? = null, onExposed: (ids: List<String>) -> Unit): ExposureTracker {
    val scope = rememberCoroutineScope()
    val report by rememberUpdatedState(onExposed)
    val seen by rememberUpdatedState(onSeen)
    val tracker = remember(key) { ExposureTracker(scope, rule, if (onSeen == null) null else { id -> seen?.invoke(id) }) { report(it) } }
    val shown by rememberUpdatedState(rememberPageVisible() && enabled)
    val tabActive = LocalTabActive.current
    val overlay = LocalOverlay.current
    val covers = LocalOverlayStack.current.entries
    LaunchedEffect(tracker) {
        snapshotFlow { shown && tabActive.value && covers.isEmpty() && !overlay.isLoading }.collect { tracker.active = it }
    }
    DisposableEffect(tracker) { onDispose { tracker.active = false } }
    return tracker
}

/** [bottomInset] 页面底部被导航栏等盖住的高度，盖住的部分不算露出 */
@Composable
fun Modifier.exposure(tracker: ExposureTracker, id: String, bottomInset: Dp = 0.dp): Modifier {
    val holder = remember(tracker, id) { Any() }
    val inset = with(LocalDensity.current) { bottomInset.toPx() }
    DisposableEffect(holder) { onDispose { tracker.update(holder, id, 0f) } }
    return onGloballyPositioned { tracker.update(holder, id, it.visibleRatio(inset)) }
}

private fun LayoutCoordinates.visibleRatio(bottomInset: Float): Float {
    val area = size.width.toFloat() * size.height
    if (!isAttached || area <= 0f) return 0f
    val seen = boundsInRoot()
    val height = minOf(seen.bottom, findRootCoordinates().size.height - bottomInset) - seen.top
    return if (height <= 0f || seen.width <= 0f) 0f else seen.width * height / area
}
