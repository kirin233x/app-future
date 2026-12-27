package com.carai.app.uikit.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import com.carai.app.core.perf.PageLoad
import com.carai.app.core.perf.PageOutcome

/** 当前页面的打开过程，见 [PageLoad] */
val LocalPageLoad = staticCompositionLocalOf<PageLoad?> { null }

/** 汇报这一块的状态，[outcome] 为 null 表示还在加载。`StateView` 和分页列表已经调用，自己画加载状态的页面才需要写 */
@Composable
fun ReportPageLoad(outcome: PageOutcome?) {
    val load = LocalPageLoad.current ?: return
    if (load.finished) return
    val block = remember { Any() }
    if (outcome == null) SideEffect { load.loading(block) }
    else LaunchedEffect(outcome) {
        // 等内容真正画出来
        withFrameNanos { }
        load.shown(block, outcome)
    }
    DisposableEffect(block) { onDispose { load.gone(block) } }
}
