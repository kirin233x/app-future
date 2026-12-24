package com.carai.app.uikit.components.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animateDpAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.extension.keyboardHeightChange
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.composed
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/** 当前页面的软键盘高度。Kuikly 只通过输入框的事件给出键盘高度，所以由 [reportKeyboard] 汇报 */
@Stable
internal class KeyboardState {
    private var owner: Any? = null
    var height by mutableStateOf(0.dp)
        private set

    fun report(from: Any, value: Dp) {
        owner = from
        height = value
    }

    /** 输入框没等键盘收起就离开了组合（弹窗关闭），收不到高度归零的事件 */
    fun release(from: Any) {
        if (owner === from) { owner = null; height = 0.dp }
    }
}

internal val LocalKeyboardState = staticCompositionLocalOf<KeyboardState?> { null }

/** 挂在 BasicTextField 上：弹窗、底部面板会随键盘上移，不被挡住 */
fun Modifier.reportKeyboard(): Modifier = composed {
    val state = LocalKeyboardState.current ?: return@composed Modifier
    val token = remember { Any() }
    DisposableEffect(state) { onDispose { state.release(token) } }
    val listener = remember(state) { Modifier.keyboardHeightChange { state.report(token, it.height.dp) } }
    listener
}

@Composable
internal fun animatedKeyboardHeight(): Dp {
    val target = LocalKeyboardState.current?.height ?: 0.dp
    return animateDpAsState(target, tween(AppMotion.NORMAL, easing = AppMotion.enter)).value
}

/**
 * 键盘弹起时把内容顶上去，用在底部的输入栏上。页面里的输入框要用 `AppTextField` / `AppTextArea`（它们会汇报键盘高度）。
 * @param inset 内容已经留出的底部安全区，键盘弹起时不重复计算
 */
@Composable
fun Modifier.keyboardPadding(inset: Dp = 0.dp): Modifier = padding(bottom = (animatedKeyboardHeight() - inset).coerceAtLeast(0.dp))
