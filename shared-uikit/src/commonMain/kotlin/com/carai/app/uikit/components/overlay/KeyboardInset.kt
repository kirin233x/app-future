package com.carai.app.uikit.components.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animateDpAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.extension.keyboardHeightChange
import com.tencent.kuikly.compose.extension.nativeRef
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.focus.onFocusChanged
import com.tencent.kuikly.compose.ui.layout.onSizeChanged
import com.tencent.kuikly.compose.ui.platform.LocalConfiguration
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.base.DeclarativeBaseView
import kotlinx.coroutines.delay

/**
 * 一层界面（页面本身，或一个弹窗 / 面板）的软键盘状态。
 *
 * - 键盘高度整页共用一份：Kuikly 只通过输入框的事件给出高度，而且 Android 上所有输入框都会收到
 * - 正在输入的是哪个输入框，每层各记各的：只有含焦点输入框的那一层让开键盘，弹窗里打字时后面的页面不动
 */
@Stable
internal class KeyboardState(parent: KeyboardState? = null) {
    private val raw: MutableState<Dp> = parent?.raw ?: mutableStateOf(0.dp)

    /** 正在输入的输入框，在别的层里则为 null */
    var focused by mutableStateOf<KeyboardField?>(null)
        private set

    /** 正在输入的输入框变高（多行文字换行）时加一，让它重新滚到可见处 */
    var resized by mutableIntStateOf(0)
        private set

    /** 本层要让开的高度 */
    val height: Dp get() = if (focused != null) raw.value else 0.dp

    fun report(value: Dp) { raw.value = value }

    fun focus(field: KeyboardField, value: Boolean) {
        if (value) focused = field else if (focused === field) focused = null
    }

    fun resize(field: KeyboardField) { if (focused === field) resized++ }

    /** 输入框没等键盘收起就离开了组合（弹窗关闭），收不到高度归零的事件 */
    fun release(field: KeyboardField) {
        if (focused === field) { focused = null; raw.value = 0.dp }
    }
}

/** 一个输入框，[view] 用来算它在屏幕上的位置 */
internal class KeyboardField { var view: DeclarativeBaseView<*, *>? = null }

internal val LocalKeyboardState = staticCompositionLocalOf<KeyboardState?> { null }

/**
 * 直接用 BasicTextField 时必须挂上，否则键盘会挡住它。`AppTextField` 等底座输入组件已经带了。
 *
 * 不能写成 `Modifier.composed { }`：BasicTextField 只把能直接识别的事件交给原生输入框，包在 composed 里的会挂到外层容器上，永远收不到键盘高度。
 */
@Composable
fun Modifier.reportKeyboard(): Modifier {
    val state = LocalKeyboardState.current ?: return this
    val field = remember { KeyboardField() }
    DisposableEffect(state) { onDispose { state.release(field) } }
    return this then remember(state) {
        Modifier.nativeRef { field.view = this }
            .onFocusChanged { state.focus(field, it.isFocused) }
            .onSizeChanged { state.resize(field) }
            .keyboardHeightChange { state.report(it.height.dp) }
    }
}

@Composable
internal fun animatedKeyboardHeight(): Dp {
    val target = LocalKeyboardState.current?.height ?: 0.dp
    return animateDpAsState(target, tween(AppMotion.NORMAL, easing = AppMotion.enter)).value
}

/**
 * 页面让开键盘：整页变矮（底部按钮、输入栏正好落在键盘上方），再把正在输入的输入框滚到可见处；页面不能滚动时整页上移。
 * [OverlayHost][com.carai.app.uikit.components.OverlayHost] 已经给每个页面包好，页面不用处理键盘。
 * @param bottomInset 页面自己留出的底部安全区，键盘已经盖住了它，不重复计算
 */
@Composable
internal fun KeyboardAvoidingPage(bottomInset: Dp, content: @Composable () -> Unit) {
    var pan by remember { mutableStateOf(0.dp) }
    // 横屏时键盘上方没剩多少：再矮下去不能滚动的内容会被挤没，剩下的靠整页上移
    val room = (LocalConfiguration.current.pageViewHeight.dp - MinPageHeight).coerceAtLeast(0.dp)
    val padding = (animatedKeyboardHeight() - bottomInset).coerceIn(0.dp, room)
    val shift by animateDpAsState(pan, tween(AppMotion.NORMAL, easing = AppMotion.enter))
    RevealFocusedField(bottomInset, room, { pan }) { pan = it }
    Box(Modifier.fillMaxSize().offset(y = -shift).padding(bottom = padding)) { content() }
}

/** 弹窗 / 面板用自己的键盘状态，见 [KeyboardState]。上移由它们自己处理 */
@Composable
internal fun KeyboardLayer(content: @Composable () -> Unit) {
    val parent = LocalKeyboardState.current
    val state = remember(parent) { KeyboardState(parent) }
    CompositionLocalProvider(LocalKeyboardState provides state) {
        RevealFocusedField(0.dp, null, { 0.dp }) {}
        content()
    }
}

/**
 * @param room 页面最多变矮多少，null 表示不限
 * @param pan 整页当前已经上移了多少
 * @param onPan 输入框滚动后仍被盖住（不在滚动容器里、横屏）时，整页要上移多少才能露出它
 */
@Composable
private fun RevealFocusedField(bottomInset: Dp, room: Dp?, pan: () -> Dp, onPan: (Dp) -> Unit) {
    val state = LocalKeyboardState.current ?: return
    val field = state.focused
    val height = state.height
    LaunchedEffect(field, height, state.resized) {
        val view = field?.view
        if (view == null || height <= 0.dp) { onPan(0.dp); return@LaunchedEffect }
        // 先按变矮后的高度滚动，和页面变矮同时进行；等页面稳定后再校正一次
        view.revealInScroller(shrink = (height - bottomInset).coerceIn(0.dp, room ?: height).value)
        delay(AppMotion.NORMAL + SETTLE_MILLIS)
        if (view.revealInScroller(shrink = 0f)) delay(AppMotion.NORMAL + SETTLE_MILLIS)
        onPan(view.coveredBy(height.value, pan().value).dp)
    }
}

/** 键盘弹起后页面至少保留的高度 */
private val MinPageHeight = 320.dp

private const val SETTLE_MILLIS = 60L
