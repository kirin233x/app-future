package com.carai.app.uikit.util

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.components.overlay.LocalOverlayStack
import com.tencent.kuikly.compose.extension.nativeRef
import com.tencent.kuikly.compose.extension.setProp
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.composed
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.semantics.contentDescription
import com.tencent.kuikly.compose.ui.semantics.role
import com.tencent.kuikly.compose.ui.semantics.semantics
import com.tencent.kuikly.compose.ui.semantics.stateDescription
import com.tencent.kuikly.core.base.ViewRef
import com.tencent.kuikly.core.manager.PagerManager
import kotlinx.coroutines.delay

/**
 * 给读屏软件的说明。有文字的按钮不用写，会自动读里面的文字；只有图标的一定要写 [label]。
 * ```
 * Modifier.a11y(i18n("ui_close")).throttleClick { … }
 * ```
 * 放在点击前面。
 * @param selected 选中了才读「已选中」。Tab、单选项等只靠颜色区分的一定要传
 * @param state 其他状态，如「已开启」；变化时会自动播报
 */
fun Modifier.a11y(label: String? = null, selected: Boolean = false, state: String? = null, role: Role? = null): Modifier {
    val stateText = state ?: if (selected) i18n("ui_selected") else null
    return semantics {
        if (label != null) contentDescription = label
        if (stateText != null) stateDescription = stateText
        if (role != null) this.role = role
    }
}

/** 开关、勾选、单选的角色。iOS 渲染层给勾选框固定带上「已选中」，没勾的也会读错，所以 iOS 用按钮，状态由 `a11y(state = ..)` 读出来 */
internal val CheckRole: Role get() = if (PagerManager.getCurrentPager().pageData.isIOS) Role.Button else Role.Checkbox

/** 控件的完整状态：[state]（开关）加上「处理中」「不可用」。只写其中一个，读屏的人会不知道为什么点不动 */
internal fun Modifier.a11yState(state: String?, enabled: Boolean, loading: Boolean, label: String? = null): Modifier {
    val reason = if (loading) i18n("ui_busy") else if (!enabled) i18n("ui_disabled") else null
    return a11y(label, state = listOfNotNull(state, reason).joinToString(i18n("common_list_separator")).ifEmpty { null })
}

/** 只是为了让输入框好点中：读屏时不算一个单独的按钮 */
internal fun Modifier.tapToFocus(enabled: Boolean = true, onTap: () -> Unit): Modifier =
    if (enabled) pointerInput(Unit) { detectTapGestures { onTap() } } else this

/**
 * 底座的点击都经过这里：带按钮角色，不可用时读出来；读屏打开时记住点的是哪个，弹窗关闭后焦点回到它。
 * [source] 为 null 时用默认的按压效果
 */
internal fun Modifier.a11yClickable(enabled: Boolean, role: Role, source: MutableInteractionSource? = null, onClick: () -> Unit): Modifier = composed {
    val described = if (enabled) Modifier else Modifier.a11y(state = i18n("ui_disabled"))
    if (!LocalScreenReader.current) return@composed described.tap(enabled, role, source, onClick)
    val stack = LocalOverlayStack.current
    val self = remember { arrayOfNulls<ViewRef<*>>(1) }
    described.nativeRef { self[0] = it }.tap(enabled, role, source) { stack.lastClicked = self[0]; onClick() }
}

private fun Modifier.tap(enabled: Boolean, role: Role, source: MutableInteractionSource?, onClick: () -> Unit): Modifier =
    if (source == null) clickable(enabled = enabled, role = role, onClick = onClick)
    else clickable(source, indication = null, enabled = enabled, role = role, onClick = onClick)

/** 读屏是否打开，BasePage 提供。页面开着时用户也可能打开或关掉读屏 */
internal val LocalScreenReader = compositionLocalOf { false }

/**
 * 读屏跳过这个组件和里面的所有内容，显示和点击不受影响。用在被弹窗盖住、移到屏幕外的内容上。
 * 协议 `a11yHidden` 见 docs/modules/native-view.md
 */
internal fun Modifier.hiddenFromReader(hidden: Boolean): Modifier = setProp("a11yHidden", if (hidden) "1" else "0")

/** 弹窗的标题：打开后读屏焦点移到这里，否则会停在被盖住的内容上 */
internal fun Modifier.focusWhenOpened(): Modifier = composed {
    if (!LocalScreenReader.current) return@composed this
    val self = remember { arrayOfNulls<ViewRef<*>>(1) }
    LaunchedEffect(Unit) {
        // 等进场动画结束，位置定了再移
        delay(FOCUS_DELAY_MS)
        self[0]?.view?.accessibilityFocus()
    }
    nativeRef { self[0] = it }
}

private const val FOCUS_DELAY_MS = 400L
