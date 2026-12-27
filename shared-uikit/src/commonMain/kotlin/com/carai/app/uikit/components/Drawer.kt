package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.tapToFocus
import com.tencent.kuikly.compose.BackHandler
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.gestures.Orientation
import com.tencent.kuikly.compose.foundation.gestures.draggable
import com.tencent.kuikly.compose.foundation.gestures.rememberDraggableState
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

enum class DrawerSide { LEFT, RIGHT }

/**
 * 侧滑抽屉（筛选面板、车辆列表、侧边导航）。放在页面根 Box 的最后，盖住整页；遮罩随位置变深，
 * 点遮罩、朝边缘拖动、按返回键都会关闭。进场退场都有动画，所以始终留在组合里、用 [visible] 控制。
 *
 * 页面内实现而不是 Dialog：Dialog 里拿不到主题和 LocalOverlay。
 * ```
 * Box(Modifier.fillMaxSize()) { Page(); AppDrawer(open, { open = false }, DrawerSide.RIGHT) { FilterPanel() } }
 * ```
 */
@Composable
fun AppDrawer(
    visible: Boolean,
    onDismiss: () -> Unit,
    side: DrawerSide = DrawerSide.LEFT,
    width: Dp = 304.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val open = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) open.animateTo(1f, tween(AppMotion.SLOW, easing = AppMotion.enter))
        else open.animateTo(0f, tween(AppMotion.NORMAL, easing = AppMotion.standard))
    }
    val present by remember { derivedStateOf { open.value > 0f } }
    if (!present && !visible) return

    if (visible) BackHandler(onDismiss)
    val scope = rememberCoroutineScope()
    val widthPx = with(LocalDensity.current) { width.toPx() }
    // 朝关闭方向为正
    val sign = if (side == DrawerSide.LEFT) -1f else 1f
    val drag = rememberDraggableState { dx -> scope.launch { open.snapTo((open.value - dx * sign / widthPx).coerceIn(0f, 1f)) } }
    val radius = AppDimens.radiusSheet
    val shape = if (side == DrawerSide.LEFT) RoundedCornerShape(topEnd = radius, bottomEnd = radius) else RoundedCornerShape(topStart = radius, bottomStart = radius)

    Box(
        Modifier.fillMaxSize().draggable(drag, Orientation.Horizontal, onDragStopped = { velocity ->
            if (open.value < 0.6f || velocity * sign > widthPx * 1.5f) onDismiss()
            else scope.launch { open.animateTo(1f, tween(AppMotion.NORMAL, easing = AppMotion.enter)) }
        }),
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = open.value }.background(AppColors.mask)
                .a11y(i18n("ui_close")).plainClick(onClick = onDismiss),
        )
        Column(
            Modifier.align(if (side == DrawerSide.LEFT) Alignment.CenterStart else Alignment.CenterEnd).width(width).fillMaxHeight()
                .graphicsLayer { translationX = sign * (1f - open.value) * size.width }
                .clip(shape).background(AppColors.cardBg)
                // 吃掉点击，避免点到面板空白处时落到遮罩上
                .tapToFocus { },
            content = content,
        )
    }
}
