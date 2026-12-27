package com.carai.app.uikit.components.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.BackHandler
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.extension.setEvent
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxScope
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.core.base.ViewRef
import com.tencent.kuikly.core.base.event.EventHandlerFn

/** 一个浮层的进出场进度。只在 graphicsLayer / 绘制里读 [value]，避免每帧重组 */
@Stable
internal class Presence {
    private val animatable = Animatable(0f)

    /** 0 = 完全隐藏，1 = 完全显示 */
    val value: Float get() = animatable.value

    /** 是否还需要留在组合里（显示中或退场中） */
    var present by mutableStateOf(false)
        private set

    /** 遮罩透明度的额外系数（下拉面板时跟手变淡） */
    var scrimFraction by mutableFloatStateOf(1f)

    suspend fun run(visible: Boolean, enterMillis: Int, exitMillis: Int, onHidden: () -> Unit) {
        if (visible) {
            scrimFraction = 1f
            present = true
            // 首帧要组合并创建原生视图，耗时较长；等它画完再开始，动画才不会跳帧
            withFrameNanos { }
            withFrameNanos { }
            animatable.animateTo(1f, tween(enterMillis, easing = AppMotion.enter))
        } else if (present) {
            animatable.animateTo(0f, tween(exitMillis, easing = AppMotion.exit))
            present = false
            onHidden()
        }
    }
}

@Composable
internal fun rememberPresence(
    visible: Boolean,
    enterMillis: Int = AppMotion.NORMAL,
    exitMillis: Int = AppMotion.FAST,
    onHidden: () -> Unit = {},
): Presence {
    val presence = remember { Presence() }
    val hidden by rememberUpdatedState(onHidden)
    LaunchedEffect(visible) { presence.run(visible, enterMillis, exitMillis) { hidden() } }
    return presence
}

/**
 * 模态浮层的公共骨架：遮罩淡入淡出、点外部 / 返回键关闭、拦截触摸、退场结束后才移出组合。
 * 弹窗、底部面板、菜单、全屏模态都基于它，自己只负责用 [Presence.value] 画内容的进出场。
 * @param onHidden 退场动画结束（可以清数据了）
 */
@Composable
internal fun OverlayLayer(
    visible: Boolean,
    onDismiss: () -> Unit,
    enterMillis: Int = AppMotion.NORMAL,
    exitMillis: Int = AppMotion.FAST,
    scrim: Color = AppColors.mask,
    dismissOnOutside: Boolean = true,
    dismissOnBack: Boolean = true,
    onHidden: () -> Unit = {},
    content: @Composable BoxScope.(Presence) -> Unit,
) {
    val stack = LocalOverlayStack.current
    val openedFrom = remember { arrayOfNulls<ViewRef<*>>(1) }
    if (visible && openedFrom[0] == null) openedFrom[0] = stack.lastClicked
    val presence = rememberPresence(visible, enterMillis, exitMillis) {
        openedFrom[0]?.view?.accessibilityFocus()
        openedFrom[0] = null
        onHidden()
    }
    if (!presence.present) return
    val dismiss by rememberUpdatedState(onDismiss)
    val outside by rememberUpdatedState(dismissOnOutside)
    OverlayPortal(modal = visible) {
        Box(Modifier.fillMaxSize()) {
            // 触摸拦截与遮罩分成两层：iOS 上透明度为 0 的视图收不到触摸
            Box(Modifier.fillMaxSize().blockTouches { if (outside) dismiss() }) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = presence.value * presence.scrimFraction }.background(scrim))
            }
            content(presence)
            // 退场期间不再响应内容上的点击，避免快速连点触发两次
            if (!visible) Box(Modifier.fillMaxSize().blockTouches())
        }
        if (visible) BackHandler { if (dismissOnBack) dismiss() }
    }
}

private val swallow: EventHandlerFn = { }

/**
 * 拦截落在本层的触摸：Compose 手势由 pointerInput 吃掉；下层的列表是原生滚动，要再注册一个原生点击事件才不会穿透。
 */
internal fun Modifier.blockTouches(onTap: () -> Unit = {}): Modifier =
    this.setEvent("click", swallow).pointerInput(Unit) { detectTapGestures { onTap() } }
