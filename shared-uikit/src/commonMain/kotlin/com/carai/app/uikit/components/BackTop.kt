package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.spring
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch

/**
 * 返回顶部：列表滚过 [showAfter] 项后从右下角弹出，点击平滑回顶。叠在列表所在的 Box 里。
 * ```
 * Box { LazyColumn(state = list) { … }; BackTop(list, Modifier.align(Alignment.BottomEnd).padding(16.dp)) }
 * ```
 */
@Composable
fun BackTop(list: LazyListState, modifier: Modifier = Modifier, showAfter: Int = 6, backdrop: GlassBackdrop? = null) {
    val scope = rememberCoroutineScope()
    val visible by remember(list, showAfter) { derivedStateOf { list.firstVisibleItemIndex >= showAfter } }
    BackTop(visible, modifier, backdrop) { scope.launch { list.animateScrollToItem(0) } }
}

/** 自己控制显示时机的版本（瀑布流、网格） */
@Composable
fun BackTop(visible: Boolean, modifier: Modifier = Modifier, backdrop: GlassBackdrop? = null, onClick: () -> Unit) {
    val show = animateFloatAsState(if (visible) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 500f))
    val present by remember { derivedStateOf { show.value > 0.01f } }
    if (!visible && !present) return
    Box(
        modifier.size(AppDimens.touchTarget).graphicsLayer {
            alpha = show.value.coerceIn(0f, 1f)
            scaleX = 0.6f + 0.4f * show.value
            scaleY = scaleX
        }.a11y(i18n("ui_back_to_top")).throttleClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GlassBackground(Modifier.fillMaxSize(), cornerRadius = AppDimens.touchTarget / 2, backdrop = backdrop)
        AppIcon(AppIcons.TO_TOP, size = AppDimens.iconM)
    }
}
