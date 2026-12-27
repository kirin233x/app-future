package com.carai.app.uikit.components.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.tencent.kuikly.core.base.ViewRef

/**
 * 页面内的浮层栈：组件写在页面任意深处，内容画到 OverlayHost 里，后打开的在上。
 *
 * 为什么不用 Kuikly 的 Dialog：它开原生窗口，一定盖住 toast；内容不在主题的组合范围内（深色主题下会变浅色、取不到 LocalOverlay）；
 * 且窗口吃掉全部触摸，做不了可穿透的提示。
 */
@Stable
internal class OverlayStack {
    val entries = mutableStateListOf<OverlayEntry>()

    /** 读屏打开时，最后点的组件。弹窗关闭后焦点回到它 */
    var lastClicked: ViewRef<*>? = null
}

@Stable
internal class OverlayEntry(val id: Any) {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
    var locals by mutableStateOf<CompositionLocalContext?>(null)
}

internal val LocalOverlayStack = staticCompositionLocalOf<OverlayStack> { error("OverlayHost 未提供（页面需继承 BasePage）") }

/** 把 [content] 送到浮层栈里渲染，保留调用处的 CompositionLocal */
@Composable
internal fun OverlayPortal(content: @Composable () -> Unit) {
    val stack = LocalOverlayStack.current
    val locals = currentCompositionLocalContext
    val entry = remember { OverlayEntry(Any()) }
    SideEffect {
        entry.content = content
        entry.locals = locals
    }
    DisposableEffect(stack) {
        stack.entries.add(entry)
        onDispose { stack.entries.remove(entry) }
    }
}

@Composable
internal fun OverlayStackContent(stack: OverlayStack) {
    stack.entries.forEach { entry ->
        key(entry.id) {
            val locals = entry.locals
            val content = entry.content
            if (locals != null && content != null) CompositionLocalProvider(locals) { KeyboardLayer(content) }
        }
    }
}

/** 不经过浮层栈、但盖住了整个页面的内容（开屏）用它登记，页面据此暂停曝光统计 */
@Composable
internal fun CoversPage() {
    val stack = LocalOverlayStack.current
    DisposableEffect(stack) {
        val entry = OverlayEntry(Any()).also(stack.entries::add)
        onDispose { stack.entries.remove(entry) }
    }
}
