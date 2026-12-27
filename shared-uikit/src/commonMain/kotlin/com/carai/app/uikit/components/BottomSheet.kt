package com.carai.app.uikit.components

import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.carai.app.uikit.window.FloatingMaxWidth
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.overlay.OverlayLayer
import com.carai.app.uikit.components.overlay.Presence
import com.carai.app.uikit.components.overlay.animatedKeyboardHeight
import com.carai.app.uikit.components.overlay.blockTouches
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.focusWhenOpened
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.animate
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.detectVerticalDragGestures
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.layout.onSizeChanged
import com.tencent.kuikly.compose.ui.platform.LocalConfiguration
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 面板哪里可以下拉关闭：[HEADER] 拖拽条和标题栏（内容里有列表 / 滚轮时用）；[ALL] 整个面板；[NONE] 不可下拉 */
enum class SheetDrag { HEADER, ALL, NONE }

/**
 * 底部面板（半模态）。所有从底部弹出的内容都用它。滑入滑出、下拉关闭、返回键关闭、避让安全区与键盘。
 * 组件要一直留在组合里、用 [visible] 控制显隐，这样关闭时才有退场动画。
 * ```
 * AppBottomSheet(show, onDismiss = { show = false }, title = "筛选") { … }
 * ```
 * @param bottomInset 底部安全区，默认自动取，一般不用传
 * @param leading 标题栏左侧（如「取消」），[trailing] 右侧（如「确定」），标题始终居中
 * @param maxHeightFraction 最高占屏幕的比例；内容更高时，在内容里用 LazyColumn 滚动
 */
@Composable
fun AppBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    bottomInset: Float = 0f,
    containerColor: Color = AppColors.floatBg,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    drag: SheetDrag = SheetDrag.HEADER,
    maxHeightFraction: Float = 0.88f,
    dismissOnOutside: Boolean = true,
    onHidden: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val dismiss by rememberUpdatedState(onDismiss)
    OverlayLayer(visible, onDismiss, AppMotion.SLOW, AppMotion.NORMAL, dismissOnOutside = dismissOnOutside, onHidden = onHidden) { presence ->
        val config = LocalConfiguration.current
        val scope = rememberCoroutineScope()
        val sheet = remember { SheetDragState(presence, scope) }
        // 退场途中又被打开：回到原位
        val shown by rememberUpdatedState(visible)
        LaunchedEffect(visible) { if (visible) sheet.settle() }
        val keyboard = animatedKeyboardHeight()
        val safeBottom = if (keyboard > 0.dp) 0.dp else maxOf(bottomInset, config.safeAreaInsets.bottom).dp
        val shape = RoundedCornerShape(topStart = AppDimens.radiusSheet, topEnd = AppDimens.radiusSheet)
        val dragModifier = Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = { sheet.release(FLING_VELOCITY.dp.toPx(), { shown }) { dismiss() } },
                onDragCancel = { sheet.settle() },
            ) { change, dy -> sheet.dragBy(dy, change.uptimeMillis) }
        }
        Box(Modifier.fillMaxSize().padding(bottom = keyboard), contentAlignment = Alignment.BottomCenter) {
            Column(
                modifier.graphicsLayer {
                    // 高度还没量出来的第一帧先放到屏幕外，避免闪一下
                    val h = if (sheet.height > 0f) sheet.height else config.pageViewHeight.dp.toPx()
                    translationY = sheet.offset + (1f - presence.value) * (h - sheet.offset)
                }.widthIn(max = FloatingMaxWidth).fillMaxWidth().heightIn(max = (config.pageViewHeight * maxHeightFraction).dp - keyboard)
                    .onSizeChanged { sheet.height = it.height.toFloat() }
                    .clip(shape).background(containerColor).blockTouches()
                    .then(if (drag == SheetDrag.ALL) dragModifier else Modifier),
            ) {
                SheetHeader(title, leading, trailing, drag != SheetDrag.NONE, if (drag == SheetDrag.HEADER) dragModifier else Modifier)
                Column(Modifier.fillMaxWidth().weight(1f, fill = false), content = content)
                Box(Modifier.height(safeBottom))
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String?, leading: (@Composable () -> Unit)?, trailing: (@Composable () -> Unit)?, handle: Boolean, modifier: Modifier) {
    val hasBar = title != null || leading != null || trailing != null
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (handle) Box(Modifier.fillMaxWidth().height(if (hasBar) 14.dp else 22.dp), contentAlignment = if (hasBar) Alignment.BottomCenter else Alignment.Center) {
            Box(Modifier.size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(AppColors.disabled.copy(alpha = 0.6f)))
        }
        if (hasBar) Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = AppDimens.space2)) {
            if (title != null) Text(
                title, Modifier.align(Alignment.Center).focusWhenOpened().padding(horizontal = 72.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = AppFonts.title, color = AppColors.textPrimary, fontWeight = FontWeight.Bold),
            )
            if (leading != null) Box(Modifier.align(Alignment.CenterStart)) { leading() }
            if (trailing != null) Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
        }
    }
}

/** 标题栏里的文字按钮，与标题垂直居中，点击区够大 */
@Composable
fun SheetTextButton(text: String, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val color = when {
        !enabled -> AppColors.disabled
        primary -> AppColors.brand
        else -> AppColors.textSecondary
    }
    Box(modifier.height(AppDimens.touchTarget).throttleClick(enabled = enabled, onClick = onClick).padding(horizontal = AppDimens.space2), contentAlignment = Alignment.Center) {
        Text(text, style = TextStyle(fontSize = AppFonts.subtitle, color = color, fontWeight = if (primary) FontWeight.Medium else FontWeight.Normal))
    }
}

/** 下拉跟手的位移。松手后：拉过 1/4 高度或快速下甩则关闭，否则弹回 */
private class SheetDragState(private val presence: Presence, private val scope: CoroutineScope) {
    var height by mutableFloatStateOf(0f)
    var offset by mutableFloatStateOf(0f)
        private set
    private var lastTime = 0L
    private var velocity = 0f
    private var settling: Job? = null

    fun dragBy(dy: Float, time: Long) {
        settling?.cancel()
        moveTo((offset + dy).coerceAtLeast(0f))
        // 松手前最后几次移动的平均速度，单位 px/s
        if (time > lastTime) velocity = velocity * 0.4f + dy / (time - lastTime) * 1000f * 0.6f
        lastTime = time
    }

    fun release(flingVelocity: Float, isVisible: () -> Boolean, onDismiss: () -> Unit) {
        val close = offset > height * CLOSE_FRACTION || (velocity > flingVelocity && offset > 0f)
        velocity = 0f
        if (!close) return settle()
        onDismiss()
        // 调用方没有关闭（例如先弹「放弃编辑？」）：弹回原位，不停在半路
        scope.launch {
            repeat(2) { withFrameNanos { } }
            if (isVisible()) settle()
        }
    }

    fun settle() {
        settling?.cancel()
        if (offset == 0f) return
        settling = scope.launch { animate(offset, 0f, animationSpec = tween(AppMotion.NORMAL, easing = AppMotion.enter)) { v, _ -> moveTo(v) } }
    }

    private fun moveTo(value: Float) {
        offset = value
        presence.scrimFraction = if (height > 0f) 1f - 0.7f * (value / height).coerceIn(0f, 1f) else 1f
    }
}

private const val CLOSE_FRACTION = 0.25f
private const val FLING_VELOCITY = 900
